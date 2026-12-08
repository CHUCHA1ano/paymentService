package com.innowise.paymentservice.exception;

public class MissingClaimException extends RuntimeException {

    public MissingClaimException(String message) {
        super(message);
    }
}
