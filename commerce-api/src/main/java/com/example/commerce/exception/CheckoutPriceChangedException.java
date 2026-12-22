package com.example.commerce.exception;

public class CheckoutPriceChangedException extends RuntimeException {
    public CheckoutPriceChangedException(String message) {
        super(message);
    }
}
