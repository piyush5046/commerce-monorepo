package com.example.commerce.service;

import com.example.commerce.entity.PaymentStatus;
import com.stripe.exception.StripeException;
import com.stripe.model.checkout.Session;
import com.stripe.net.RequestOptions;
import com.stripe.param.checkout.SessionCreateParams;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "app.payment.provider", havingValue = "stripe", matchIfMissing = true)
public class StripePaymentProvider implements PaymentProvider {

    private final String secretKey;

    public StripePaymentProvider(@Value("${app.stripe.secret-key:}") String secretKey) {
        this.secretKey = secretKey;
    }

    @Override
    public PaymentResult createCheckoutSession(CheckoutRequest request) {
        if (secretKey.isBlank()) {
            throw new PaymentProviderException("Stripe is not configured. Set STRIPE_SECRET_KEY.");
        }
        if (!"STRIPE".equalsIgnoreCase(request.paymentMethod())) {
            throw new IllegalArgumentException("Stripe Checkout requires payment method STRIPE");
        }

        long amountMinor = request.amount().movePointRight(2).longValueExact();
        SessionCreateParams params = SessionCreateParams.builder()
            .setMode(SessionCreateParams.Mode.PAYMENT)
            .setSuccessUrl(request.successUrl())
            .setCancelUrl(request.cancelUrl())
            .setClientReferenceId(request.orderId().toString())
            .putMetadata("orderId", request.orderId().toString())
            .putMetadata("orderNumber", request.orderNumber())
            .addLineItem(
                SessionCreateParams.LineItem.builder()
                    .setQuantity(1L)
                    .setPriceData(
                        SessionCreateParams.LineItem.PriceData.builder()
                            .setCurrency(request.currency())
                            .setUnitAmount(amountMinor)
                            .setProductData(
                                SessionCreateParams.LineItem.PriceData.ProductData.builder()
                                    .setName("Order " + request.orderNumber())
                                    .build()
                            )
                            .build()
                    )
                    .build()
            )
            .build();

        RequestOptions options = RequestOptions.builder()
            .setApiKey(secretKey)
            .setIdempotencyKey(request.idempotencyKey())
            .build();
        try {
            Session session = Session.create(params, options);
            if (session.getId() == null || session.getUrl() == null || session.getUrl().isBlank()) {
                throw new PaymentProviderException("Stripe returned a Checkout Session without an ID or URL.");
            }
            return new PaymentResult(
                PaymentStatus.PENDING,
                session.getId(),
                session.getUrl()
            );
        } catch (StripeException ex) {
            throw new PaymentProviderException("Could not create a Stripe Checkout session.", ex);
        }
    }
}
