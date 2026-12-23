package com.example.commerce.service;

import com.example.commerce.dto.CompleteGuestOrderClaimRequestDTO;
import com.example.commerce.entity.GuestOrderClaimToken;
import com.example.commerce.entity.Order;
import com.example.commerce.entity.Role;
import com.example.commerce.entity.User;
import com.example.commerce.exception.ResourceNotFoundException;
import com.example.commerce.repository.GuestOrderClaimTokenRepository;
import com.example.commerce.repository.OrderRepository;
import com.example.commerce.repository.UserRepository;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class GuestOrderClaimService {
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final GuestOrderClaimTokenRepository tokens;
    private final OrderRepository orders;
    private final UserRepository users;
    private final NotificationOutboxService notifications;
    private final OrderActivityService activity;
    private final String frontendBaseUrl;

    public GuestOrderClaimService(
        GuestOrderClaimTokenRepository tokens,
        OrderRepository orders,
        UserRepository users,
        NotificationOutboxService notifications,
        OrderActivityService activity,
        @Value("${app.frontend.base-url:http://localhost:4200}") String frontendBaseUrl
    ) {
        this.tokens = tokens;
        this.orders = orders;
        this.users = users;
        this.notifications = notifications;
        this.activity = activity;
        this.frontendBaseUrl = frontendBaseUrl.replaceAll("/+$", "");
    }

    @Transactional
    public void requestClaim(String accountEmail, String guestAccessToken) {
        User user = users.findByEmailIgnoreCase(accountEmail)
            .orElseThrow(() -> new AccessDeniedException("Authenticated account not found."));
        if (user.getRole() != Role.CUSTOMER) {
            throw new AccessDeniedException("Only customer accounts can claim guest orders.");
        }
        Order order = orders.findGuestOrderForClaim(GuestOrderService.hash(guestAccessToken))
            .orElseThrow(() -> new ResourceNotFoundException("Guest order not found or already claimed."));
        if (order.getUser() != null || order.getGuestEmail() == null
            || !order.getGuestEmail().equalsIgnoreCase(user.getEmail())) {
            throw new AccessDeniedException("This guest order cannot be claimed by this account.");
        }

        Instant now = Instant.now();
        if (tokens.existsByOrder_IdAndCreatedAtAfter(order.getId(), now.minus(1, ChronoUnit.MINUTES))) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,
                "A guest order confirmation was recently sent. Check your email before requesting another.");
        }
        tokens.invalidateActiveForOrder(order.getId(), now);

        byte[] random = new byte[32];
        SECURE_RANDOM.nextBytes(random);
        String rawToken = Base64.getUrlEncoder().withoutPadding().encodeToString(random);
        GuestOrderClaimToken claimToken = new GuestOrderClaimToken();
        claimToken.setUser(user);
        claimToken.setOrder(order);
        claimToken.setTokenHash(GuestOrderService.hash(rawToken));
        claimToken.setExpiresAt(now.plus(30, ChronoUnit.MINUTES));
        tokens.saveAndFlush(claimToken);

        String link = frontendBaseUrl + "/claim-guest-order?token=" + rawToken;
        notifications.enqueueAccountMessage(
            "guest-order-claim:" + claimToken.getId(),
            user.getEmail(),
            "Confirm guest order claim",
            "Confirm that you want to add order " + order.getOrderNumber()
                + " to your account within 30 minutes:\n" + link
                + "\n\nIf you did not request this, you can ignore this email."
        );
    }

    @Transactional
    public void completeClaim(CompleteGuestOrderClaimRequestDTO request) {
        Instant now = Instant.now();
        GuestOrderClaimToken claimToken = tokens
            .findByTokenHashAndUsedAtIsNullAndExpiresAtAfter(GuestOrderService.hash(request.token()), now)
            .orElseThrow(() -> new ResponseStatusException(
                HttpStatus.BAD_REQUEST, "This guest order confirmation link is invalid or expired."
            ));

        User user = claimToken.getUser();
        Order order = claimToken.getOrder();
        if (order.getUser() != null || order.getGuestAccessTokenHash() == null
            || order.getGuestEmail() == null || !order.getGuestEmail().equalsIgnoreCase(user.getEmail())) {
            throw new ResponseStatusException(
                HttpStatus.BAD_REQUEST, "This guest order confirmation link is invalid or expired."
            );
        }

        user.setEmailVerified(true);
        order.setUser(user);
        order.setGuestEmail(null);
        order.setGuestAccessTokenHash(null);
        order.setIdempotencyKey(UUID.randomUUID().toString());
        claimToken.setUsedAt(now);
        tokens.invalidateActiveForOrder(order.getId(), now);
        activity.record(order, "ORDER", "CLAIMED", user.getEmail());
        notifications.enqueueAccountMessage(
            "guest-order-claimed:" + order.getId(),
            user.getEmail(),
            "Guest order added to your account",
            "Order " + order.getOrderNumber() + " is now available in your account order history."
        );
    }
}
