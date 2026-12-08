package com.innowise.paymentservice.exception;

/**
 * The client-supplied amount does not match the order total. Mapped to 409: the
 * request is syntactically valid but conflicts with the current order state.
 */
public class OrderAmountMismatchException extends RuntimeException {

    public OrderAmountMismatchException(String message) {
        super(message);
    }
}
