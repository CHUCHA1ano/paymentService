package com.innowise.paymentservice.integration;

import com.innowise.paymentservice.event.CreatePaymentEvent;
import com.innowise.paymentservice.model.entity.Payment;
import com.innowise.paymentservice.model.entity.PaymentStatus;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultMatcher;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class PaymentApiIntegrationTest extends AbstractPaymentIntegrationTest {

    @Test
    void createPaymentWithEvenNumberReturnsSuccessAndPublishesEvent() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        stubOrder(orderId, userId, "NEW", "10.00");
        stubRandomNumber(42);

        MvcResult result = mockMvc.perform(post("/api/payments")
                        .with(userJwt(userId))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"orderId":"%s","paymentAmount":10.00}
                                """.formatted(orderId)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.orderId").value(orderId.toString()))
                .andExpect(jsonPath("$.userId").value(userId.toString()))
                .andExpect(jsonPath("$.status").value("SUCCESS"))
                .andExpect(jsonPath("$.paymentAmount").value(10.00))
                .andReturn();

        String paymentId = JsonPath.read(result.getResponse().getContentAsString(), "$.id");
        Payment stored = mongoTemplate.findById(paymentId, Payment.class);
        assertEquals(PaymentStatus.SUCCESS, stored.getStatus());
        assertEquals(userId.toString(), stored.getUserId());
        assertEquals(orderId.toString(), stored.getOrderId());

        List<String> events = consumePaymentEvents(orderId, Duration.ofSeconds(15));
        assertFalse(events.isEmpty(), "CREATE_PAYMENT event was not published");
        CreatePaymentEvent event = objectMapper.readValue(events.get(0), CreatePaymentEvent.class);
        assertEquals(CreatePaymentEvent.TYPE, event.eventType());
        assertEquals(paymentId, event.paymentId());
        assertEquals(orderId, event.orderId());
        assertEquals(userId, event.userId());
        assertEquals(PaymentStatus.SUCCESS, event.status());
    }

    @Test
    void createPaymentWithOddNumberReturnsFailedAndPublishesEvent() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        stubOrder(orderId, userId, "NEW", "15.50");
        stubRandomNumber(7);

        mockMvc.perform(post("/api/payments")
                        .with(userJwt(userId))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"orderId":"%s","paymentAmount":15.50}
                                """.formatted(orderId)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("FAILED"));

        List<String> events = consumePaymentEvents(orderId, Duration.ofSeconds(15));
        assertFalse(events.isEmpty(), "CREATE_PAYMENT event was not published");
        CreatePaymentEvent event = objectMapper.readValue(events.get(0), CreatePaymentEvent.class);
        assertEquals(PaymentStatus.FAILED, event.status());
        assertEquals(new BigDecimal("15.50"), event.paymentAmount());
    }

    @Test
    void createPaymentRejectsInvalidAmount() throws Exception {
        mockMvc.perform(post("/api/payments")
                        .with(userJwt(UUID.randomUUID()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"orderId":"%s","paymentAmount":-1}
                                """.formatted(UUID.randomUUID())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.paymentAmount").exists());
    }

    @Test
    void createPaymentForMissingOrderReturnsNotFound() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        stubMissingOrder(orderId);

        mockMvc.perform(post("/api/payments")
                        .with(userJwt(userId))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"orderId":"%s","paymentAmount":10.00}
                                """.formatted(orderId)))
                .andExpect(status().isNotFound());

        assertEquals(0, mongoTemplate.findAll(Payment.class).size());
    }

    @Test
    void createPaymentForAnotherUsersOrderReturnsForbidden() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        stubOrder(orderId, UUID.randomUUID(), "NEW", "10.00");

        mockMvc.perform(post("/api/payments")
                        .with(userJwt(userId))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"orderId":"%s","paymentAmount":10.00}
                                """.formatted(orderId)))
                .andExpect(status().isForbidden());

        assertEquals(0, mongoTemplate.findAll(Payment.class).size());
    }

    @Test
    void createPaymentWhenOrderOwnerIsInactiveReturnsForbidden() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        stubOrderAccessDenied(orderId);

        mockMvc.perform(post("/api/payments")
                        .with(userJwt(userId))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"orderId":"%s","paymentAmount":10.00}
                                """.formatted(orderId)))
                .andExpect(status().isForbidden());

        assertEquals(0, mongoTemplate.findAll(Payment.class).size());
    }

    @Test
    void createPaymentForAlreadyPaidOrderReturnsConflict() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        stubOrder(orderId, userId, "PAID", "10.00");

        mockMvc.perform(post("/api/payments")
                        .with(userJwt(userId))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"orderId":"%s","paymentAmount":10.00}
                                """.formatted(orderId)))
                .andExpect(status().isConflict());

        assertEquals(0, mongoTemplate.findAll(Payment.class).size());
    }

    @Test
    void createPaymentWithMismatchedAmountReturnsConflict() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        stubOrder(orderId, userId, "NEW", "1000.00");

        mockMvc.perform(post("/api/payments")
                        .with(userJwt(userId))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"orderId":"%s","paymentAmount":0.01}
                                """.formatted(orderId)))
                .andExpect(status().isConflict());

        assertEquals(0, mongoTemplate.findAll(Payment.class).size());
    }

    @Test
    void createPaymentWhenOrderServiceFailsReturnsBadGateway() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        stubOrderServiceFailure(orderId);

        mockMvc.perform(post("/api/payments")
                        .with(userJwt(userId))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"orderId":"%s","paymentAmount":10.00}
                                """.formatted(orderId)))
                .andExpect(status().isBadGateway());

        assertEquals(0, mongoTemplate.findAll(Payment.class).size());
    }

    @Test
    void idempotencyKeyReplayReturnsSamePaymentAndSingleDocument() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        stubOrder(orderId, userId, "NEW", "10.00");
        stubRandomNumber(42);

        MvcResult first = createPayment(userId, orderId, "10.00", "key-1");
        MvcResult second = createPayment(userId, orderId, "10.00", "key-1", status().isOk());

        String firstId = JsonPath.read(first.getResponse().getContentAsString(), "$.id");
        String secondId = JsonPath.read(second.getResponse().getContentAsString(), "$.id");
        assertEquals(firstId, secondId);
        assertEquals(1, mongoTemplate.findAll(Payment.class).size());
    }

    @Test
    void reusingIdempotencyKeyForDifferentAmountReturnsConflict() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        stubOrder(orderId, userId, "NEW", "10.00");
        stubRandomNumber(42);

        createPayment(userId, orderId, "10.00", "key-1");

        mockMvc.perform(post("/api/payments")
                        .with(userJwt(userId))
                        .header("Idempotency-Key", "key-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"orderId":"%s","paymentAmount":20.00}
                                """.formatted(orderId)))
                .andExpect(status().isConflict());

        assertEquals(1, mongoTemplate.findAll(Payment.class).size());
    }

    @Test
    void secondPaymentForSameOrderReturnsTheOriginalPayment() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        stubOrder(orderId, userId, "NEW", "10.00");
        stubRandomNumber(42);

        MvcResult first = createPayment(userId, orderId, "10.00", null);
        MvcResult second = createPayment(userId, orderId, "10.00", null, status().isOk());

        String firstId = JsonPath.read(first.getResponse().getContentAsString(), "$.id");
        String secondId = JsonPath.read(second.getResponse().getContentAsString(), "$.id");
        assertEquals(firstId, secondId);
        assertEquals(1, mongoTemplate.findAll(Payment.class).size());
    }

    @Test
    void secondPaymentForSameOrderWithDifferentAmountReturnsConflict() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        stubOrder(orderId, userId, "NEW", "10.00");
        stubRandomNumber(42);

        createPayment(userId, orderId, "10.00", null);

        mockMvc.perform(post("/api/payments")
                        .with(userJwt(userId))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"orderId":"%s","paymentAmount":20.00}
                                """.formatted(orderId)))
                .andExpect(status().isConflict());

        assertEquals(1, mongoTemplate.findAll(Payment.class).size());
    }

    @Test
    void requestWithoutTokenReturnsUnauthorized() throws Exception {
        mockMvc.perform(get("/api/payments"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void missingPaymentReturnsNotFound() throws Exception {
        mockMvc.perform(get("/api/payments/{id}", "missing")
                        .with(userJwt(UUID.randomUUID())))
                .andExpect(status().isNotFound());
    }

    @Test
    void randomApiFailureReturnsBadGateway() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        stubOrder(orderId, userId, "NEW", "10.00");
        stubRandomNumberFailure();

        mockMvc.perform(post("/api/payments")
                        .with(userJwt(userId))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"orderId":"%s","paymentAmount":10.00}
                                """.formatted(orderId)))
                .andExpect(status().isBadGateway());

        assertEquals(0, mongoTemplate.findAll(Payment.class).size());
    }

    @Test
    void regularUserSeesOnlyOwnPayments() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID otherUserId = UUID.randomUUID();
        savePayment(userId, UUID.randomUUID(), "SUCCESS", "10.00", Instant.now());
        savePayment(otherUserId, UUID.randomUUID(), "FAILED", "20.00", Instant.now());

        mockMvc.perform(get("/api/payments").with(userJwt(userId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].userId").value(userId.toString()));
    }

    @Test
    void adminSeesPaymentsOfAllUsersAndCanFilterByStatus() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID otherUserId = UUID.randomUUID();
        savePayment(userId, UUID.randomUUID(), "SUCCESS", "10.00", Instant.now());
        savePayment(otherUserId, UUID.randomUUID(), "FAILED", "20.00", Instant.now());

        mockMvc.perform(get("/api/payments").param("status", "SUCCESS").with(adminJwt()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].status").value("SUCCESS"));
    }

    @Test
    void regularUserCannotReadAnotherUsersPayment() throws Exception {
        UUID ownerId = UUID.randomUUID();
        Payment payment = savePayment(ownerId, UUID.randomUUID(), "SUCCESS", "10.00", Instant.now());

        mockMvc.perform(get("/api/payments/{id}", payment.getId())
                        .with(userJwt(UUID.randomUUID())))
                .andExpect(status().isForbidden());
    }

    @Test
    void adminCanReadAnyPayment() throws Exception {
        Payment payment = savePayment(UUID.randomUUID(), UUID.randomUUID(),
                "SUCCESS", "10.00", Instant.now());

        mockMvc.perform(get("/api/payments/{id}", payment.getId()).with(adminJwt()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(payment.getId()));
    }

    @Test
    void totalForCurrentUserSumsOnlyOwnPaymentsInRange() throws Exception {
        UUID userId = UUID.randomUUID();
        Instant now = Instant.now();
        savePayment(userId, UUID.randomUUID(), "SUCCESS", "10.00", now);
        savePayment(userId, UUID.randomUUID(), "FAILED", "5.50", now);
        savePayment(UUID.randomUUID(), UUID.randomUUID(), "SUCCESS", "100.00", now);
        // Outside the requested range
        savePayment(userId, UUID.randomUUID(), "SUCCESS", "1000.00",
                now.minus(Duration.ofDays(2)));

        mockMvc.perform(get("/api/payments/total")
                        .param("from", now.minus(Duration.ofHours(1)).toString())
                        .param("to", now.plus(Duration.ofHours(1)).toString())
                        .with(userJwt(userId)))
                .andExpect(status().isOk())
                // FAILED attempts are excluded from the total.
                .andExpect(jsonPath("$.totalAmount").value(10.00));
    }

    @Test
    void adminTotalSumsAllUsersAndRegularUserIsForbidden() throws Exception {
        Instant now = Instant.now();
        savePayment(UUID.randomUUID(), UUID.randomUUID(), "SUCCESS", "10.00", now);
        savePayment(UUID.randomUUID(), UUID.randomUUID(), "FAILED", "20.00", now);

        mockMvc.perform(get("/api/payments/total/all")
                        .param("from", now.minus(Duration.ofHours(1)).toString())
                        .param("to", now.plus(Duration.ofHours(1)).toString())
                        .with(adminJwt()))
                .andExpect(status().isOk())
                // Only the SUCCESS payment is counted.
                .andExpect(jsonPath("$.totalAmount").value(10.00));

        mockMvc.perform(get("/api/payments/total/all")
                        .param("from", now.minus(Duration.ofHours(1)).toString())
                        .param("to", now.plus(Duration.ofHours(1)).toString())
                        .with(userJwt(UUID.randomUUID())))
                .andExpect(status().isForbidden());
    }

    private MvcResult createPayment(UUID userId, UUID orderId, String amount,
                                    String idempotencyKey) throws Exception {
        return createPayment(userId, orderId, amount, idempotencyKey, status().isCreated());
    }

    private MvcResult createPayment(UUID userId, UUID orderId, String amount,
                                    String idempotencyKey, ResultMatcher expectedStatus)
            throws Exception {
        var request = post("/api/payments")
                .with(userJwt(userId))
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"orderId":"%s","paymentAmount":%s}
                        """.formatted(orderId, amount));
        if (idempotencyKey != null) {
            request.header("Idempotency-Key", idempotencyKey);
        }
        return mockMvc.perform(request)
                .andExpect(expectedStatus)
                .andReturn();
    }
}
