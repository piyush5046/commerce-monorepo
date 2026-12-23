package com.example.commerce.entity;

import com.example.commerce.dto.ShipmentTrackingStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.Instant;

@Entity
@Table(
    name = "shipment_tracking_events",
    uniqueConstraints = @UniqueConstraint(
        name = "uq_shipment_tracking_event_key",
        columnNames = {"order_id", "event_key"}
    )
)
public class ShipmentTrackingEvent {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "order_id", nullable = false, updatable = false)
    private Order order;

    @Column(name = "event_key", nullable = false, length = 64, updatable = false)
    private String eventKey;

    @Column(name = "event_id", length = 128, updatable = false)
    private String eventId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32, updatable = false)
    private ShipmentTrackingStatus status;

    @Column(name = "occurred_at", nullable = false, updatable = false)
    private Instant occurredAt;

    @Column(length = 120, updatable = false)
    private String location;

    @Column(name = "resolved_at")
    private Instant resolvedAt;

    @Column(name = "resolution_note", length = 1000)
    private String resolutionNote;

    @Column(name = "resolved_by", length = 255)
    private String resolvedBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected ShipmentTrackingEvent() {}

    public ShipmentTrackingEvent(
        Order order,
        String eventKey,
        String eventId,
        ShipmentTrackingStatus status,
        Instant occurredAt,
        String location
    ) {
        this.order = order;
        this.eventKey = eventKey;
        this.eventId = eventId;
        this.status = status;
        this.occurredAt = occurredAt;
        this.location = location;
    }

    @PrePersist
    void onCreate() {
        if (createdAt == null) createdAt = Instant.now();
    }

    public Long getId() { return id; }
    public Order getOrder() { return order; }
    public String getEventKey() { return eventKey; }
    public String getEventId() { return eventId; }
    public ShipmentTrackingStatus getStatus() { return status; }
    public Instant getOccurredAt() { return occurredAt; }
    public String getLocation() { return location; }
    public Instant getResolvedAt() { return resolvedAt; }
    public String getResolutionNote() { return resolutionNote; }
    public String getResolvedBy() { return resolvedBy; }
    public void resolve(String note, String actor, Instant resolvedAt) {
        this.resolutionNote = note;
        this.resolvedBy = actor;
        this.resolvedAt = resolvedAt;
    }
}
