package com.example.commerce.service;

import com.example.commerce.entity.PaymentStatus;
import java.math.BigDecimal;

public interface PaymentProvider {
    PaymentResult createCheckoutSession(CheckoutRequest request);

    record CheckoutRequest(
        Long orderId,
        String orderNumber,
        BigDecimal amount,
        String currency,
        String paymentMethod,
        String idempotencyKey,
        String successUrl,
        String cancelUrl
    ) {}

    record PaymentResult(PaymentStatus status, String providerReference, String checkoutUrl) {}
}
