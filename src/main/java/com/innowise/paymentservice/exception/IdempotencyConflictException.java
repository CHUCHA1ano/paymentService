package com.innowise.paymentservice.exception;

/**
 * An idempotency key was reused for a request with a different order or amount.
 * Replaying a request with the same key must return the original result, not
 * silently create a different payment.
 */
public class IdempotencyConflictException extends RuntimeException {

    public IdempotencyConflictException(String message) {
        super(message);
    }
}
