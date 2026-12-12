package com.innowise.paymentservice.integration;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.innowise.paymentservice.model.entity.Payment;
import com.innowise.paymentservice.model.entity.PaymentStatus;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.testcontainers.kafka.KafkaContainer;
import org.testcontainers.mongodb.MongoDBContainer;
import org.testcontainers.utility.DockerImageName;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.UUID;

import static com.github.tomakehurst.wiremock.client.WireMock.forbidden;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.notFound;
import static com.github.tomakehurst.wiremock.client.WireMock.ok;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.serverError;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.options;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;

/**
 * Singleton-container pattern: MongoDB, Kafka and WireMock are started once per
 * JVM and shared by all integration test classes.
 * <p>
 * WireMock replaces random.org and the internal orderService API, so both
 * integration points are deterministic. The Liquibase runner executes against
 * the real MongoDB container, which also verifies the changelog and the indexes.
 */
@SpringBootTest
@AutoConfigureMockMvc
public abstract class AbstractPaymentIntegrationTest {

    static final String CREATE_PAYMENT_TOPIC = "create-payment";

    static final MongoDBContainer MONGO =
            new MongoDBContainer(DockerImageName.parse("mongo:7"));

    static final KafkaContainer KAFKA =
            new KafkaContainer(DockerImageName.parse("apache/kafka:4.0.0"));

    static final WireMockServer WIREMOCK = new WireMockServer(options().dynamicPort());

    static {
        MONGO.start();
        KAFKA.start();
        WIREMOCK.start();
    }

    @DynamicPropertySource
    static void overrideProperties(DynamicPropertyRegistry registry) {
        // Testcontainers returns a URI without a database; Boot 4 rejects an empty one.
        registry.add("spring.mongodb.uri",
                () -> MONGO.getConnectionString().replaceAll("/+$", "") + "/paymentdb");
        registry.add("spring.kafka.bootstrap-servers", KAFKA::getBootstrapServers);
        registry.add("app.random-api.url",
                () -> WIREMOCK.baseUrl() + "/integers");
        registry.add("app.random-api.connect-timeout", () -> "2s");
        registry.add("app.random-api.read-timeout", () -> "2s");
        // WireMock also replaces the internal orderService API.
        registry.add("app.integration.order-service.url", WIREMOCK::baseUrl);
        registry.add("app.integration.order-service.api-key", () -> "test-internal-key");
        registry.add("app.integration.order-service.connect-timeout", () -> "2s");
        registry.add("app.integration.order-service.read-timeout", () -> "2s");
    }

    @Autowired
    protected MockMvc mockMvc;

    @Autowired
    protected MongoTemplate mongoTemplate;

    @Autowired
    protected ObjectMapper objectMapper;

    @BeforeEach
    void resetState() {
        WIREMOCK.resetAll();
        // Drop documents only: the collection and the Liquibase indexes stay intact.
        mongoTemplate.remove(new Query(), Payment.class);
    }

    protected static void stubRandomNumber(int number) {
        WIREMOCK.stubFor(get(urlPathEqualTo("/integers"))
                .willReturn(ok(String.valueOf(number))));
    }

    protected static void stubRandomNumberFailure() {
        WIREMOCK.stubFor(get(urlPathEqualTo("/integers"))
                .willReturn(serverError()));
    }

    /**
     * Stubs the internal orderService endpoint with a minimal order payload.
     * The payment service only reads id, userId, status and totalPrice.
     */
    protected static void stubOrder(UUID orderId, UUID userId, String status, String totalPrice) {
        WIREMOCK.stubFor(get(urlPathEqualTo("/api/internal/orders/" + orderId))
                .willReturn(okJson("""
                        {"id":"%s","userId":"%s","status":"%s","totalPrice":%s}
                        """.formatted(orderId, userId, status, totalPrice))));
    }

    protected static void stubMissingOrder(UUID orderId) {
        WIREMOCK.stubFor(get(urlPathEqualTo("/api/internal/orders/" + orderId))
                .willReturn(notFound()));
    }

    protected static void stubOrderServiceFailure(UUID orderId) {
        WIREMOCK.stubFor(get(urlPathEqualTo("/api/internal/orders/" + orderId))
                .willReturn(serverError()));
    }

    /**
     * orderService answers 403 when the order owner is inactive or not allowed
     * to pay. It is a business outcome, not an infrastructure failure.
     */
    protected static void stubOrderAccessDenied(UUID orderId) {
        WIREMOCK.stubFor(get(urlPathEqualTo("/api/internal/orders/" + orderId))
                .willReturn(forbidden()));
    }

    protected static RequestPostProcessor userJwt(UUID userId) {
        return jwt().jwt(j -> j.claim("user_id", userId.toString()))
                .authorities(new SimpleGrantedAuthority("ROLE_USER"));
    }

    protected static RequestPostProcessor adminJwt() {
        return jwt().jwt(j -> j.claim("user_id", UUID.randomUUID().toString()))
                .authorities(new SimpleGrantedAuthority("ROLE_ADMIN"));
    }

    protected Payment savePayment(UUID userId, UUID orderId, String status,
                                  String amount, Instant timestamp) {
        Payment payment = Payment.builder()
                .userId(userId.toString())
                .orderId(orderId.toString())
                .status(PaymentStatus.valueOf(status))
                .paymentAmount(new BigDecimal(amount))
                .timestamp(timestamp)
                .build();
        return mongoTemplate.save(payment);
    }

    /**
     * Reads the topic from the beginning and returns messages matching the
     * order id, so events produced by other test methods are ignored.
     */
    protected List<String> consumePaymentEvents(UUID orderId, Duration timeout) {
        Properties properties = new Properties();
        properties.put(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, KAFKA.getBootstrapServers());
        properties.put(ConsumerConfig.GROUP_ID_CONFIG, "payment-test-" + UUID.randomUUID());
        properties.put(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class);
        properties.put(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class);
        properties.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");

        List<String> matching = new ArrayList<>();
        try (KafkaConsumer<String, String> consumer = new KafkaConsumer<>(properties)) {
            consumer.subscribe(List.of(CREATE_PAYMENT_TOPIC));
            long deadline = System.nanoTime() + timeout.toNanos();
            while (matching.isEmpty() && System.nanoTime() < deadline) {
                for (ConsumerRecord<String, String> record : consumer.poll(Duration.ofMillis(500))) {
                    if (orderId.toString().equals(record.key())) {
                        matching.add(record.value());
                    }
                }
            }
        }
        return matching;
    }
}
