package com.example.commerce.dto;

import com.example.commerce.entity.ReturnStatus;
import java.time.Instant;

public record ReturnRequestResponseDTO(
    Long id,
    Long orderId,
    ReturnStatus status,
    String reason,
    String adminNote,
    Instant requestedAt,
    Instant reviewedAt,
    Instant receivedAt,
    Instant completedAt
) {}
