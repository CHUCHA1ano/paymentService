package com.innowise.paymentservice.exception;

/**
 * The order referenced by a payment does not exist. Mapped to 404 so a caller
 * cannot create a payment for an arbitrary order id.
 */
public class OrderNotFoundException extends RuntimeException {

    public OrderNotFoundException(String message) {
        super(message);
    }
}
