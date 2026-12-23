package com.example.commerce.service;

import com.example.commerce.dto.ShipmentTrackingEventResponseDTO;
import com.example.commerce.dto.ShipmentTrackingTimelineDTO;
import com.example.commerce.dto.ShipmentTrackingWebhookRequestDTO;
import com.example.commerce.entity.Order;
import com.example.commerce.entity.ShipmentTrackingEvent;
import com.example.commerce.exception.ResourceNotFoundException;
import com.example.commerce.repository.OrderRepository;
import com.example.commerce.repository.ShipmentTrackingEventRepository;
import com.example.commerce.repository.UserRepository;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

@Service
public class ShipmentTrackingEventService {
    private final ShipmentTrackingEventRepository events;
    private final OrderRepository orders;
    private final UserRepository users;

    public ShipmentTrackingEventService(
        ShipmentTrackingEventRepository events,
        OrderRepository orders,
        UserRepository users
    ) {
        this.events = events;
        this.orders = orders;
        this.users = users;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public Optional<String> append(Order order, ShipmentTrackingWebhookRequestDTO request, Instant occurredAt) {
        String location = normalizeLocation(request.location());
        String eventId = request.eventId() == null || request.eventId().isBlank()
            ? null
            : request.eventId().trim();
        String key = eventKey(order.getId(), request, location, eventId);
        var existing = events.findByOrder_IdAndEventKey(order.getId(), key);
        if (existing.isPresent()) {
            ShipmentTrackingEvent saved = existing.get();
            if (saved.getStatus() != request.status()
                || !Objects.equals(saved.getLocation(), location)
                || (request.occurredAt() != null && !saved.getOccurredAt().equals(occurredAt))) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Tracking event ID was reused with different data.");
            }
            return Optional.empty();
        }
        events.save(new ShipmentTrackingEvent(order, key, eventId, request.status(), occurredAt, location));
        return Optional.of(key);
    }

    @Transactional(readOnly = true)
    public ShipmentTrackingTimelineDTO listForUser(Long orderId, Authentication auth, int page, int size) {
        Order order = orders.findById(orderId)
            .orElseThrow(() -> new ResourceNotFoundException("Order not found with id: " + orderId));
        if (auth == null || auth.getName() == null) {
            throw new AccessDeniedException("Authentication required");
        }
        var user = users.findByEmailIgnoreCase(auth.getName())
            .orElseThrow(() -> new AccessDeniedException("Authenticated user not found"));
        boolean admin = auth.getAuthorities().stream()
            .anyMatch(authority -> "ROLE_ADMIN".equals(authority.getAuthority()));
        if (!admin && (order.getUser() == null || !order.getUser().getId().equals(user.getId()))) {
            throw new AccessDeniedException("You do not have access to this order");
        }
        return timeline(orderId, page, size);
    }

    @Transactional(readOnly = true)
    public ShipmentTrackingTimelineDTO listForGuest(String accessToken, int page, int size) {
        String tokenHash = GuestOrderService.hash(accessToken);
        Order order = orders.findByGuestAccessTokenHash(tokenHash)
            .orElseThrow(() -> new ResourceNotFoundException("Guest order not found."));
        return timeline(order.getId(), page, size);
    }

    private ShipmentTrackingTimelineDTO timeline(Long orderId, int page, int size) {
        var result = events.findByOrder_IdOrderByOccurredAtAscIdAsc(orderId, PageRequest.of(page, size));
        return new ShipmentTrackingTimelineDTO(
            result.getContent().stream()
                .map(event -> new ShipmentTrackingEventResponseDTO(
                    event.getId(), event.getStatus(), event.getOccurredAt(), event.getLocation()
                ))
                .toList(),
            result.getNumber(),
            result.hasNext()
        );
    }

    private String eventKey(
        Long orderId,
        ShipmentTrackingWebhookRequestDTO request,
        String location,
        String eventId
    ) {
        String identity = eventId == null
            ? String.join("\n",
                orderId.toString(),
                normalizeCarrier(request.carrier()),
                request.trackingNumber().trim().toLowerCase(Locale.ROOT),
                request.status().name(),
                request.occurredAt() == null ? "" : request.occurredAt().toString(),
                location == null ? "" : location.toLowerCase(Locale.ROOT))
            : "provider-event\n" + orderId + "\n" + eventId;
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                .digest(identity.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 is not available.", ex);
        }
    }

    private String normalizeCarrier(String carrier) {
        return carrier.toLowerCase(Locale.ROOT).replaceAll("[^a-z]", "");
    }

    private String normalizeLocation(String location) {
        return location == null || location.isBlank() ? null : location.trim();
    }
}
