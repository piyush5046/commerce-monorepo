package com.example.commerce.dto;

public record AdminReturnQueueItemDTO(
    Long orderId,
    String orderNumber,
    String currency,
    String customerName,
    String customerEmail,
    ReturnRequestResponseDTO returnRequest
) {}
