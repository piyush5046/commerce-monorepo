package com.example.commerce.service;

import com.example.commerce.entity.PaymentStatus;
import java.math.BigDecimal;

public interface PaymentProvider {
    PaymentResult createCheckoutSession(CheckoutRequest request);
    boolean expireCheckoutSession(String providerReference);
    RefundResult createRefund(RefundRequest request);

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

    record RefundRequest(
        String paymentIntentReference,
        String checkoutSessionReference,
        BigDecimal amount,
        String currency,
        String idempotencyKey
    ) {}

    record RefundResult(
        PaymentStatus status,
        String providerReference,
        String paymentIntentReference
    ) {}
}
