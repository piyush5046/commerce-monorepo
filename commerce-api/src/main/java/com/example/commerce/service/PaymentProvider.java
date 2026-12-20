package com.example.commerce.service;

import java.math.BigDecimal;

public interface PaymentProvider {
    PaymentResult charge(String paymentMethod, BigDecimal amount, String idempotencyKey);

    record PaymentResult(boolean succeeded, String providerReference, String failureMessage) {}
}
