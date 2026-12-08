package com.innowise.paymentservice.exception;

/**
 * The order is not in the NEW state, so it cannot be paid again. Mapped to 409.
 */
public class OrderNotPayableException extends RuntimeException {

    public OrderNotPayableException(String message) {
        super(message);
    }
}
