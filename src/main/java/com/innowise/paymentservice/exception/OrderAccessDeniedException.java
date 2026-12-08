package com.innowise.paymentservice.exception;

/**
 * The order exists but belongs to another user. Mapped to 403 to prevent
 * horizontal privilege escalation (paying someone else's order).
 */
public class OrderAccessDeniedException extends RuntimeException {

    public OrderAccessDeniedException(String message) {
        super(message);
    }
}
