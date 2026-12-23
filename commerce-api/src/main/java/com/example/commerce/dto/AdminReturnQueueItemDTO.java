package com.example.commerce.dto;

import java.time.Instant;

public record AdminReturnQueueItemDTO(
    Long orderId,
    String orderNumber,
    String currency,
    String customerName,
    String customerEmail,
    ReturnRequestResponseDTO returnRequest,
    Instant slaDueAt,
    boolean slaOverdue
) {}
