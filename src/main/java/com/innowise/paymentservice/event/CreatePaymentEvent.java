package com.innowise.paymentservice.event;

import com.innowise.paymentservice.model.entity.Payment;
import com.innowise.paymentservice.model.entity.PaymentStatus;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.UUID;

/**
 * Message published after a payment document is stored. orderService consumes
 * it and moves the related order to PAID (SUCCESS) or CANCELLED (FAILED).
 *
 * @param eventType fixed {@link #TYPE}, so the consumer can ignore unrelated messages
 * @param eventId   unique id of this event, useful for deduplication and tracing
 * @param paymentId id of the stored payment document
 * @param orderId   order the payment belongs to; also used as the Kafka message key
 * @param eventVersion contract version; consumers reject versions they do not know
 */
public record CreatePaymentEvent(
        String eventType,
        UUID eventId,
        String paymentId,
        UUID orderId,
        UUID userId,
        PaymentStatus status,
        BigDecimal paymentAmount,
        Instant timestamp,
        String eventVersion) {

    public static final String TYPE = "CREATE_PAYMENT";
    public static final String VERSION = "1.0";
    private static final String EVENT_ID_NAMESPACE = "payment:";

    public static CreatePaymentEvent of(Payment payment) {
        return new CreatePaymentEvent(
                TYPE,
                stableEventId(payment.getId()),
                payment.getId(),
                UUID.fromString(payment.getOrderId()),
                UUID.fromString(payment.getUserId()),
                payment.getStatus(),
                payment.getPaymentAmount(),
                payment.getTimestamp(),
                VERSION);
    }

    /**
     * Derived from the payment id, so a repeated publish carries the same event
     * id. Consumers can use it for deduplication.
     */
    private static UUID stableEventId(String paymentId) {
        return UUID.nameUUIDFromBytes(
                (EVENT_ID_NAMESPACE + paymentId).getBytes(StandardCharsets.UTF_8));
    }
}
