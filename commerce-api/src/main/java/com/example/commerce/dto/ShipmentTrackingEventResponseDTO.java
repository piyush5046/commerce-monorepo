package com.example.commerce.dto;

import java.time.Instant;

public record ShipmentTrackingEventResponseDTO(
    Long id,
    ShipmentTrackingStatus status,
    Instant occurredAt,
    String location
) {}
