package com.example.commerce.dto;

import java.time.Instant;

public record AdminShipmentExceptionDTO(
    Long id,
    Long orderId,
    String orderNumber,
    String carrier,
    String trackingNumber,
    String trackingUrl,
    Instant occurredAt,
    String location,
    Instant resolvedAt,
    String resolutionNote,
    String resolvedBy
) {}
