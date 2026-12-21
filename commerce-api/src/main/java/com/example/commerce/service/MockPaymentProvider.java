package com.example.commerce.service;

import com.example.commerce.entity.PaymentStatus;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "app.payment.provider", havingValue = "mock")
public class MockPaymentProvider implements PaymentProvider {

    @Override
    public PaymentResult createCheckoutSession(CheckoutRequest request) {
        if ("MOCK_FAILURE".equalsIgnoreCase(request.paymentMethod())) {
            return new PaymentResult(PaymentStatus.FAILED, "mock-failed-" + UUID.randomUUID(), null);
        }
        return new PaymentResult(PaymentStatus.SUCCEEDED, "mock-success-" + UUID.randomUUID(), null);
    }

    @Override
    public boolean expireCheckoutSession(String providerReference) {
        return true;
    }

    @Override
    public RefundResult createRefund(RefundRequest request) {
        return new RefundResult(PaymentStatus.REFUNDED, "mock-refund-" + UUID.randomUUID(), null);
    }
}
