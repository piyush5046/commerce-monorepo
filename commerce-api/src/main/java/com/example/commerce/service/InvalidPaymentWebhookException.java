package com.example.commerce.service;

public class InvalidPaymentWebhookException extends RuntimeException {
    public InvalidPaymentWebhookException(String message) {
        super(message);
    }

    public InvalidPaymentWebhookException(String message, Throwable cause) {
        super(message, cause);
    }
}
