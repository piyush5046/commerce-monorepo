package com.example.commerce.controller;

import com.example.commerce.dto.CheckoutQuoteDTO;
import com.example.commerce.dto.CreateReturnRequestDTO;
import com.example.commerce.dto.GuestCheckoutRequestDTO;
import com.example.commerce.dto.GuestCheckoutResponseDTO;
import com.example.commerce.dto.GuestOrderResponseDTO;
import com.example.commerce.dto.ReturnRequestResponseDTO;
import com.example.commerce.dto.ShipmentTrackingTimelineDTO;
import com.example.commerce.dto.UpdateReturnTrackingRequestDTO;
import com.example.commerce.service.GuestOrderService;
import com.example.commerce.service.OrderService;
import com.example.commerce.service.ReturnRequestService;
import com.example.commerce.service.ShipmentTrackingEventService;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/guest-orders")
public class GuestOrderController {
    private final GuestOrderService guestOrderService;
    private final OrderService orderService;
    private final ShipmentTrackingEventService shipmentTrackingEvents;
    private final ReturnRequestService returnRequests;

    public GuestOrderController(
        GuestOrderService guestOrderService,
        OrderService orderService,
        ShipmentTrackingEventService shipmentTrackingEvents,
        ReturnRequestService returnRequests
    ) {
        this.guestOrderService = guestOrderService;
        this.orderService = orderService;
        this.shipmentTrackingEvents = shipmentTrackingEvents;
        this.returnRequests = returnRequests;
    }

    @PostMapping("/quote")
    public CheckoutQuoteDTO quote(@Valid @RequestBody GuestCheckoutRequestDTO request) {
        return orderService.quoteGuestCheckout(request);
    }

    @PostMapping
    public ResponseEntity<GuestCheckoutResponseDTO> checkout(
        @RequestHeader(name = "Idempotency-Key", required = false) String idempotencyKey,
        @Valid @RequestBody GuestCheckoutRequestDTO request
    ) {
        String key = idempotencyKey == null || idempotencyKey.isBlank()
            ? UUID.randomUUID().toString()
            : idempotencyKey.trim();
        UUID parsedKey;
        try {
            parsedKey = UUID.fromString(key);
        } catch (IllegalArgumentException ex) {
            parsedKey = null;
        }
        if (parsedKey == null || key.length() != 36 || parsedKey.version() != 4 || parsedKey.variant() != 2
            || !parsedKey.toString().equalsIgnoreCase(key)) {
            throw new org.springframework.web.server.ResponseStatusException(
                org.springframework.http.HttpStatus.BAD_REQUEST, "Invalid checkout key."
            );
        }
        GuestCheckoutResponseDTO created = guestOrderService.checkout(request, key);
        return ResponseEntity.created(URI.create("/api/guest-orders?token=" + created.accessToken())).body(created);
    }

    @GetMapping
    public GuestOrderResponseDTO getOrder(@RequestParam String token) {
        if (token == null || !token.matches("[0-9a-fA-F-]{36}")) {
            throw new org.springframework.web.server.ResponseStatusException(
                org.springframework.http.HttpStatus.BAD_REQUEST, "Invalid guest order token."
            );
        }
        return guestOrderService.getOrder(token);
    }

    @PostMapping("/returns")
    public ResponseEntity<ReturnRequestResponseDTO> requestReturn(
        @RequestHeader("X-Guest-Order-Token") String token,
        @Valid @RequestBody CreateReturnRequestDTO request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED).body(returnRequests.requestGuestReturn(token, request));
    }

    @PostMapping("/returns/{returnId}/tracking")
    public ReturnRequestResponseDTO submitReturnTracking(
        @RequestHeader("X-Guest-Order-Token") String token,
        @PathVariable Long returnId,
        @Valid @RequestBody UpdateReturnTrackingRequestDTO request
    ) {
        return returnRequests.submitGuestTracking(token, returnId, request);
    }

    @GetMapping("/shipment-events")
    public ShipmentTrackingTimelineDTO shipmentEvents(
        @RequestParam String token,
        @RequestParam(defaultValue = "0") int page,
        @RequestParam(defaultValue = "50") int size
    ) {
        if (token == null || !token.matches("[0-9a-fA-F-]{36}")) {
            throw new org.springframework.web.server.ResponseStatusException(
                org.springframework.http.HttpStatus.BAD_REQUEST, "Invalid guest order token."
            );
        }
        if (page < 0 || size < 1 || size > 100) {
            throw new org.springframework.web.server.ResponseStatusException(
                org.springframework.http.HttpStatus.BAD_REQUEST, "Invalid shipment timeline page or size"
            );
        }
        return shipmentTrackingEvents.listForGuest(token, page, size);
    }
}
