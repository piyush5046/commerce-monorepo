package com.example.commerce.dto;

import com.example.commerce.entity.OrderStatus;
import jakarta.validation.constraints.NotNull;

public record UpdateOrderStatusRequestDTO(
    @NotNull(message = "Status is required")
    OrderStatus status
) {}
