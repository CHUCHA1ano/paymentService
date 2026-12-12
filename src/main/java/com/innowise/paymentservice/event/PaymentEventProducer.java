package com.innowise.paymentservice.event;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Service;
import tools.jackson.databind.ObjectMapper;

/**
 * Publishes payment events to Kafka. The payload is serialized explicitly with
 * Jackson and sent as a string: this keeps the producer independent of Kafka
 * type headers and of the Jackson version used by the consumer service.
 * <p>
 * The send is best-effort: the payment is already persisted, so a broker outage
 * is logged instead of failing the request.
 */
@Service
public class PaymentEventProducer {

    private static final Logger log = LoggerFactory.getLogger(PaymentEventProducer.class);

    private final KafkaTemplate<String, String> kafkaTemplate;
    private final ObjectMapper objectMapper;
    private final String topic;

    public PaymentEventProducer(KafkaTemplate<String, String> kafkaTemplate,
                                ObjectMapper objectMapper,
                                @Value("${app.kafka.topics.create-payment}") String topic) {
        this.kafkaTemplate = kafkaTemplate;
        this.objectMapper = objectMapper;
        this.topic = topic;
    }

    public void publish(CreatePaymentEvent event) {
        String payload;
        try {
            payload = objectMapper.writeValueAsString(event);
        } catch (Exception ex) {
            log.error("Failed to serialize {} event for payment {}",
                    event.eventType(), event.paymentId(), ex);
            return;
        }

        try {
            kafkaTemplate.send(topic, event.orderId().toString(), payload)
                    .whenComplete((result, ex) -> {
                        if (ex != null) {
                            log.error("Failed to publish {} event for payment {}",
                                    event.eventType(), event.paymentId(), ex);
                        } else {
                            log.debug("Published {} event for payment {}",
                                    event.eventType(), event.paymentId());
                        }
                    });
        } catch (Exception ex) {
            log.error("Failed to publish {} event for payment {}",
                    event.eventType(), event.paymentId(), ex);
        }
    }
}
