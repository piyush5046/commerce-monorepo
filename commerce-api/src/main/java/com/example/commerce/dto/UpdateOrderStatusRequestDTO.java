package com.example.commerce.dto;

import com.example.commerce.entity.OrderStatus;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record UpdateOrderStatusRequestDTO(
    @NotNull(message = "Status is required")
    OrderStatus status,
    @Size(max = 80, message = "Carrier must be at most 80 characters")
    String carrier,
    @Size(max = 120, message = "Tracking number must be at most 120 characters")
    String trackingNumber
) {}
