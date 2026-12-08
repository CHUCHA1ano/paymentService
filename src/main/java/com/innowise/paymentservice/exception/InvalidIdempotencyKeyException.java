package com.innowise.paymentservice.exception;

/**
 * The Idempotency-Key header is present but empty or too long. Mapped to 400.
 */
public class InvalidIdempotencyKeyException extends RuntimeException {

    public InvalidIdempotencyKeyException(String message) {
        super(message);
    }
}
