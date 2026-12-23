package com.example.commerce.service;

import com.example.commerce.dto.GuestCheckoutRequestDTO;
import com.example.commerce.dto.GuestCheckoutResponseDTO;
import com.example.commerce.dto.GuestOrderResponseDTO;
import com.example.commerce.dto.OrderResponseDTO;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class GuestOrderService {
    private final OrderService orderService;
    private final NotificationOutboxService notifications;
    private final String frontendBaseUrl;

    public GuestOrderService(
        OrderService orderService,
        NotificationOutboxService notifications,
        @Value("${app.frontend.base-url:http://localhost:4200}") String frontendBaseUrl
    ) {
        this.orderService = orderService;
        this.notifications = notifications;
        this.frontendBaseUrl = frontendBaseUrl.replaceAll("/+$", "");
    }

    @Transactional
    public GuestCheckoutResponseDTO checkout(GuestCheckoutRequestDTO request, String idempotencyKey) {
        String token = idempotencyKey;
        OrderResponseDTO order = orderService.createGuestOrder(request, idempotencyKey, hash(token));
        notifications.enqueueAccountMessage(
            "guest-order-confirmation:" + order.id(),
            request.email().trim(),
            "Order confirmed - " + order.orderNumber(),
            "Your order " + order.orderNumber() + " has been created.\n"
                + "Total: " + order.currency() + " " + order.totalAmount().toPlainString() + ".\n\n"
                + "View your order and payment status using this secure link:\n"
                + frontendBaseUrl + "/guest-orders?token=" + token
        );
        return new GuestCheckoutResponseDTO(order, token);
    }

    @Transactional(readOnly = true)
    public GuestOrderResponseDTO getOrder(String accessToken) {
        return new GuestOrderResponseDTO(orderService.getGuestOrder(hash(accessToken)));
    }

    public static String hash(String token) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                .digest(token.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 is not available", ex);
        }
    }
}
