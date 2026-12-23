package com.example.commerce.dto;

import com.example.commerce.entity.ReturnStatus;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public record ReturnRequestResponseDTO(
    Long id,
    Long orderId,
    ReturnStatus status,
    String reason,
    BigDecimal refundAmount,
    List<ReturnItemResponseDTO> items,
    String adminNote,
    String returnCarrier,
    String returnTrackingNumber,
    String returnTrackingUrl,
    Instant requestedAt,
    Instant reviewedAt,
    Instant receivedAt,
    Instant completedAt,
    ReturnExchangeResponseDTO exchange
) {}
