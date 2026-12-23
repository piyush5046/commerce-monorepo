package com.example.commerce.service;

import com.example.commerce.dto.ShipmentTrackingStatus;
import com.example.commerce.dto.ShipmentTrackingWebhookRequestDTO;
import com.example.commerce.entity.Order;
import com.example.commerce.entity.OrderStatus;
import com.example.commerce.entity.PaymentStatus;
import com.example.commerce.exception.ResourceNotFoundException;
import com.example.commerce.repository.OrderRepository;
import com.example.commerce.repository.PaymentRepository;
import jakarta.validation.Validator;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HexFormat;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

@Service
public class ShipmentTrackingWebhookService {
    private static final String SIGNATURE_ALGORITHM = "HmacSHA256";

    private final String webhookSecret;
    private final JsonMapper jsonMapper;
    private final Validator validator;
    private final OrderRepository orders;
    private final PaymentRepository payments;
    private final OrderActivityService activity;
    private final NotificationOutboxService notifications;
    private final ShipmentTrackingEventService trackingEvents;

    public ShipmentTrackingWebhookService(
        @Value("${app.shipment-tracking.webhook-secret:}") String webhookSecret,
        JsonMapper jsonMapper,
        Validator validator,
        OrderRepository orders,
        PaymentRepository payments,
        OrderActivityService activity,
        NotificationOutboxService notifications,
        ShipmentTrackingEventService trackingEvents
    ) {
        this.webhookSecret = webhookSecret;
        this.jsonMapper = jsonMapper;
        this.validator = validator;
        this.orders = orders;
        this.payments = payments;
        this.activity = activity;
        this.notifications = notifications;
        this.trackingEvents = trackingEvents;
    }

    @Transactional
    public void receive(String payload, String signature) {
        verifySignature(payload, signature);

        ShipmentTrackingWebhookRequestDTO request;
        try {
            request = jsonMapper.readValue(payload, ShipmentTrackingWebhookRequestDTO.class);
        } catch (JacksonException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid shipment tracking event.", ex);
        }
        var violations = validator.validate(request);
        if (!violations.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, violations.iterator().next().getMessage());
        }

        Order order = orders.findOrderForShipment(request.orderNumber())
            .orElseThrow(() -> new ResourceNotFoundException("Shipment order not found."));
        validateTrackingDetails(order, request);
        if (order.getStatus() == OrderStatus.CANCELLED) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "A cancelled order cannot receive shipment updates.");
        }
        Instant occurredAt = (request.occurredAt() == null ? Instant.now() : request.occurredAt())
            .truncatedTo(ChronoUnit.MICROS);
        if (order.getStatus() == OrderStatus.DELIVERED
            && request.status() != ShipmentTrackingStatus.DELIVERED
            && (order.getDeliveredAt() == null || occurredAt.isAfter(order.getDeliveredAt()))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Tracking event occurs after the order was delivered.");
        }
        var appendedEventKey = trackingEvents.append(order, request, occurredAt);
        if (appendedEventKey.isEmpty()) {
            if (request.status() == ShipmentTrackingStatus.DELIVERED) {
                if (order.getEstimatedDeliveryAt() != null) {
                    order.setEstimatedDeliveryAt(null);
                    orders.save(order);
                }
            } else if (order.getStatus() != OrderStatus.DELIVERED
                && updateEstimatedDelivery(order, request.estimatedDeliveryAt())) {
                orders.save(order);
            }
            return;
        }

        if (order.getStatus() == OrderStatus.CONFIRMED) {
            requireSuccessfulPayment(order);
            order.setCarrier(request.carrier().trim());
            order.setTrackingNumber(request.trackingNumber().trim());
            order.setStatus(OrderStatus.SHIPPED);
            order.setShippedAt(occurredAt);
            activity.record(order, "ORDER", OrderStatus.SHIPPED.name(), "System");
            notifications.enqueueOrderStatus(order, OrderStatus.SHIPPED);
        } else if (order.getStatus() != OrderStatus.SHIPPED && order.getStatus() != OrderStatus.DELIVERED) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Shipment update does not match the order state.");
        }

        if (request.status() == ShipmentTrackingStatus.DELIVERED) {
            order.setEstimatedDeliveryAt(null);
            if (order.getStatus() != OrderStatus.DELIVERED) {
                order.setStatus(OrderStatus.DELIVERED);
                order.setDeliveredAt(occurredAt);
                activity.record(order, "ORDER", OrderStatus.DELIVERED.name(), "System");
                notifications.enqueueOrderStatus(order, OrderStatus.DELIVERED);
            }
        } else if (order.getStatus() != OrderStatus.DELIVERED) {
            updateEstimatedDelivery(order, request.estimatedDeliveryAt());
        }
        notifications.enqueueShipmentMilestone(
            order, request.status(), appendedEventKey.get(), occurredAt, request.location()
        );
        orders.save(order);
    }

    private boolean updateEstimatedDelivery(Order order, Instant reportedEstimate) {
        if (reportedEstimate == null) return false;
        Instant estimate = reportedEstimate.truncatedTo(ChronoUnit.MICROS);
        if (estimate.equals(order.getEstimatedDeliveryAt())) return false;
        order.setEstimatedDeliveryAt(estimate);
        notifications.enqueueEstimatedDeliveryUpdate(order, estimate);
        return true;
    }

    private void verifySignature(String payload, String signature) {
        if (webhookSecret.isBlank()) {
            throw new ResponseStatusException(
                HttpStatus.SERVICE_UNAVAILABLE, "Shipment tracking webhook verification is not configured."
            );
        }
        if (signature == null || !signature.matches("(?i)[0-9a-f]{64}")) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid shipment tracking signature.");
        }
        try {
            Mac mac = Mac.getInstance(SIGNATURE_ALGORITHM);
            mac.init(new SecretKeySpec(webhookSecret.getBytes(StandardCharsets.UTF_8), SIGNATURE_ALGORITHM));
            byte[] expected = mac.doFinal(payload.getBytes(StandardCharsets.UTF_8));
            byte[] provided = HexFormat.of().parseHex(signature);
            if (!MessageDigest.isEqual(expected, provided)) {
                throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid shipment tracking signature.");
            }
        } catch (java.security.GeneralSecurityException ex) {
            throw new IllegalStateException("HMAC-SHA256 is not available.", ex);
        }
    }

    private void validateTrackingDetails(Order order, ShipmentTrackingWebhookRequestDTO request) {
        if (order.getCarrier() == null && order.getTrackingNumber() == null
            && order.getStatus() == OrderStatus.CONFIRMED) {
            return;
        }
        if (order.getCarrier() == null || order.getTrackingNumber() == null
            || !normalizeCarrier(order.getCarrier()).equals(normalizeCarrier(request.carrier()))
            || !order.getTrackingNumber().trim().equalsIgnoreCase(request.trackingNumber().trim())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Shipment details do not match the order.");
        }
    }

    private String normalizeCarrier(String carrier) {
        return carrier.toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z]", "");
    }

    private void requireSuccessfulPayment(Order order) {
        PaymentStatus status = payments.findFirstByOrderIdOrderByCreatedAtDescIdDesc(order.getId())
            .map(payment -> payment.getStatus())
            .orElse(null);
        if (status != PaymentStatus.SUCCEEDED) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "A successful payment is required before shipping.");
        }
    }
}
