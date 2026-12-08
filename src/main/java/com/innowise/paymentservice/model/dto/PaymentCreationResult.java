package com.innowise.paymentservice.model.dto;

/**
 * Result of a payment creation request. {@code created} is false when the
 * request was an idempotent replay: the controller answers 200 instead of 201
 * so clients can tell a new payment from a repeated one.
 */
public record PaymentCreationResult(PaymentResponseDto payment, boolean created) {
}
