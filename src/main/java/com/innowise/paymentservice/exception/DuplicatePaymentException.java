package com.innowise.paymentservice.exception;

/**
 * A payment already exists for the requested order. Only one payment attempt
 * per order is allowed, which keeps the order status deterministic.
 */
public class DuplicatePaymentException extends RuntimeException {

    public DuplicatePaymentException(String message) {
        super(message);
    }

    public DuplicatePaymentException(String message, Throwable cause) {
        super(message, cause);
    }
}
