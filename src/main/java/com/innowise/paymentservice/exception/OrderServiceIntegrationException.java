package com.innowise.paymentservice.exception;

/**
 * orderService is unreachable or answered with an unexpected status. Mapped to
 * 502: the failure is upstream, not in the payment request itself.
 */
public class OrderServiceIntegrationException extends RuntimeException {

    public OrderServiceIntegrationException(String message) {
        super(message);
    }

    public OrderServiceIntegrationException(String message, Throwable cause) {
        super(message, cause);
    }
}
