package com.example.commerce.service;

import com.example.commerce.dto.AdminShipmentExceptionDTO;
import com.example.commerce.dto.AdminShipmentExceptionPageDTO;
import com.example.commerce.dto.ShipmentTrackingStatus;
import com.example.commerce.entity.ShipmentTrackingEvent;
import com.example.commerce.exception.ResourceNotFoundException;
import com.example.commerce.repository.ShipmentTrackingEventRepository;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class AdminShipmentExceptionService {
    private final ShipmentTrackingEventRepository events;
    private final CarrierTrackingLinkService trackingLinks;
    private final OrderActivityService activity;
    private final NotificationOutboxService notifications;

    public AdminShipmentExceptionService(
        ShipmentTrackingEventRepository events,
        CarrierTrackingLinkService trackingLinks,
        OrderActivityService activity,
        NotificationOutboxService notifications
    ) {
        this.events = events;
        this.trackingLinks = trackingLinks;
        this.activity = activity;
        this.notifications = notifications;
    }

    @Transactional(readOnly = true)
    public AdminShipmentExceptionPageDTO list(boolean resolved, Pageable pageable) {
        Page<ShipmentTrackingEvent> result = resolved
            ? events.findByStatusAndResolvedAtIsNotNullOrderByResolvedAtDescIdDesc(
                ShipmentTrackingStatus.DELIVERY_EXCEPTION, pageable)
            : events.findByStatusAndResolvedAtIsNullOrderByOccurredAtAscIdAsc(
                ShipmentTrackingStatus.DELIVERY_EXCEPTION, pageable);
        return new AdminShipmentExceptionPageDTO(
            result.getContent().stream().map(this::toResponse).toList(),
            result.getNumber(),
            result.getSize(),
            result.getTotalElements(),
            result.getTotalPages()
        );
    }

    @Transactional
    public AdminShipmentExceptionDTO resolve(long eventId, String resolutionNote, String actor) {
        ShipmentTrackingEvent event = events.findByIdForUpdate(eventId)
            .orElseThrow(() -> new ResourceNotFoundException("Shipment exception not found."));
        if (event.getStatus() != ShipmentTrackingStatus.DELIVERY_EXCEPTION) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Tracking event is not a delivery exception.");
        }
        if (event.getResolvedAt() != null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Shipment exception is already resolved.");
        }
        event.resolve(resolutionNote.trim(), actor, Instant.now().truncatedTo(ChronoUnit.MICROS));
        events.save(event);
        activity.record(event.getOrder(), "SHIPMENT", "DELIVERY_EXCEPTION_RESOLVED", actor);
        notifications.enqueueShipmentExceptionResolution(event.getOrder(), event.getEventKey());
        return toResponse(event);
    }

    private AdminShipmentExceptionDTO toResponse(ShipmentTrackingEvent event) {
        var order = event.getOrder();
        return new AdminShipmentExceptionDTO(
            event.getId(),
            order.getId(),
            order.getOrderNumber(),
            order.getCarrier(),
            order.getTrackingNumber(),
            trackingLinks.url(order.getCarrier(), order.getTrackingNumber()),
            event.getOccurredAt(),
            event.getLocation(),
            event.getResolvedAt(),
            event.getResolutionNote(),
            event.getResolvedBy()
        );
    }
}
