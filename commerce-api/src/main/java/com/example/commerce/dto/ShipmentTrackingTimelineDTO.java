package com.example.commerce.dto;

import java.util.List;

public record ShipmentTrackingTimelineDTO(
    List<ShipmentTrackingEventResponseDTO> events,
    int page,
    boolean hasNext
) {}
