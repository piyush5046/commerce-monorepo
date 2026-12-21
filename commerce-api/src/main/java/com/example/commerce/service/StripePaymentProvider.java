package com.example.commerce.service;

import com.example.commerce.entity.PaymentStatus;
import com.stripe.exception.StripeException;
import com.stripe.model.Refund;
import com.stripe.model.checkout.Session;
import com.stripe.net.RequestOptions;
import com.stripe.param.RefundCreateParams;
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

    @Override
    public boolean expireCheckoutSession(String providerReference) {
        if (secretKey.isBlank()) {
            throw new PaymentProviderException("Stripe is not configured. Set STRIPE_SECRET_KEY.");
        }
        RequestOptions options = RequestOptions.builder()
            .setApiKey(secretKey)
            .build();
        try {
            Session session = Session.retrieve(providerReference, options);
            if ("expired".equals(session.getStatus())) return true;
            if (!"open".equals(session.getStatus())) return false;
            return "expired".equals(session.expire(options).getStatus());
        } catch (StripeException ex) {
            throw new PaymentProviderException("Could not expire the Stripe Checkout session.", ex);
        }
    }

    @Override
    public RefundResult createRefund(RefundRequest request) {
        if (secretKey.isBlank()) {
            throw new PaymentProviderException("Stripe is not configured. Set STRIPE_SECRET_KEY.");
        }
        RequestOptions apiOptions = RequestOptions.builder()
            .setApiKey(secretKey)
            .build();
        try {
            String paymentIntentReference = request.paymentIntentReference();
            if (paymentIntentReference == null || paymentIntentReference.isBlank()) {
                if (request.checkoutSessionReference() == null || request.checkoutSessionReference().isBlank()) {
                    throw new PaymentProviderException("Stripe payment reference is not available for this payment.");
                }
                Session session = Session.retrieve(request.checkoutSessionReference(), apiOptions);
                paymentIntentReference = session.getPaymentIntent();
            }
            if (paymentIntentReference == null || paymentIntentReference.isBlank()) {
                throw new PaymentProviderException("Stripe payment intent is not available for this payment.");
            }

            long amountMinor = request.amount().movePointRight(2).longValueExact();
            RefundCreateParams params = RefundCreateParams.builder()
                .setPaymentIntent(paymentIntentReference)
                .setAmount(amountMinor)
                .setCurrency(request.currency())
                .setReason(RefundCreateParams.Reason.REQUESTED_BY_CUSTOMER)
                .build();
            RequestOptions refundOptions = RequestOptions.builder()
                .setApiKey(secretKey)
                .setIdempotencyKey(request.idempotencyKey())
                .build();
            Refund refund = Refund.create(params, refundOptions);
            return new RefundResult(
                refundStatus(refund.getStatus()),
                refund.getId(),
                paymentIntentReference
            );
        } catch (StripeException ex) {
            throw new PaymentProviderException("Could not create a Stripe refund.", ex);
        }
    }

    private PaymentStatus refundStatus(String stripeStatus) {
        if (stripeStatus == null) {
            throw new PaymentProviderException("Stripe returned a refund without a status.");
        }
        return switch (stripeStatus) {
            case "succeeded" -> PaymentStatus.REFUNDED;
            case "failed", "canceled" -> PaymentStatus.REFUND_FAILED;
            case "pending" -> PaymentStatus.REFUND_PENDING;
            default -> throw new PaymentProviderException("Stripe returned an unknown refund status.");
        };
    }
}
