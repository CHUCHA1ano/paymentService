package com.innowise.paymentservice.exception;

public class RandomNumberIntegrationException extends RuntimeException {

    public RandomNumberIntegrationException(String message) {
        super(message);
    }

    public RandomNumberIntegrationException(String message, Throwable cause) {
        super(message, cause);
    }
}
