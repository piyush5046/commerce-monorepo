package com.example.commerce.service;

import java.math.BigDecimal;
import java.util.UUID;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;

@Component
@Primary
public class MockPaymentProvider implements PaymentProvider {

    @Override
    public PaymentResult charge(String paymentMethod, BigDecimal amount, String idempotencyKey) {
        if ("MOCK_FAILURE".equalsIgnoreCase(paymentMethod)) {
            return new PaymentResult(false, "mock-failed-" + UUID.randomUUID(), "Mock payment was declined");
        }
        return new PaymentResult(true, "mock-success-" + UUID.randomUUID(), null);
    }
}
