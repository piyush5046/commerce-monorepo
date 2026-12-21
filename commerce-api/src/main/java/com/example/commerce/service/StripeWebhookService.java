package com.example.commerce.service;

import com.example.commerce.entity.PaymentStatus;
import com.google.gson.JsonSyntaxException;
import com.stripe.exception.SignatureVerificationException;
import com.stripe.model.Event;
import com.stripe.model.StripeObject;
import com.stripe.model.checkout.Session;
import com.stripe.net.Webhook;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
public class StripeWebhookService {

    private final String webhookSecret;

    public StripeWebhookService(@Value("${app.stripe.webhook-secret:}") String webhookSecret) {
        this.webhookSecret = webhookSecret;
    }

    public VerifiedPaymentEvent verify(String payload, String signature) {
        if (webhookSecret.isBlank()) {
            throw new PaymentProviderException("Stripe webhook verification is not configured.");
        }

        Event event;
        try {
            event = Webhook.constructEvent(payload, signature, webhookSecret);
        } catch (SignatureVerificationException | JsonSyntaxException ex) {
            throw new InvalidPaymentWebhookException("Invalid Stripe webhook signature or payload.", ex);
        }

        PaymentStatus status = statusFor(event.getType());
        if (status == null) {
            return new VerifiedPaymentEvent(null, null, null, null, null);
        }

        StripeObject stripeObject = event.getDataObjectDeserializer().getObject()
            .orElseThrow(() -> new InvalidPaymentWebhookException("Stripe webhook session could not be decoded."));
        if (!(stripeObject instanceof Session session)) {
            throw new InvalidPaymentWebhookException("Stripe webhook did not contain a Checkout Session.");
        }

        if ("checkout.session.completed".equals(event.getType())
            && !"paid".equalsIgnoreCase(session.getPaymentStatus())) {
            return new VerifiedPaymentEvent(null, null, null, null, null);
        }

        Long orderId = parseOrderId(session.getClientReferenceId());
        return new VerifiedPaymentEvent(
            session.getId(),
            orderId,
            session.getAmountTotal(),
            session.getCurrency(),
            status
        );
    }

    private PaymentStatus statusFor(String eventType) {
        return switch (eventType) {
            case "checkout.session.completed", "checkout.session.async_payment_succeeded" ->
                PaymentStatus.SUCCEEDED;
            case "checkout.session.async_payment_failed", "checkout.session.expired" ->
                PaymentStatus.FAILED;
            default -> null;
        };
    }

    private Long parseOrderId(String clientReferenceId) {
        try {
            return Long.valueOf(clientReferenceId);
        } catch (NumberFormatException ex) {
            throw new InvalidPaymentWebhookException("Stripe Checkout Session has no valid order reference.", ex);
        }
    }

    public record VerifiedPaymentEvent(
        String sessionId,
        Long orderId,
        Long amountMinor,
        String currency,
        PaymentStatus status
    ) {}
}
