package com.example.commerce.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

public record CreateReturnItemRequestDTO(
    @NotNull(message = "An order item is required")
    @Positive(message = "Order item ID must be positive")
    Long orderItemId,
    @Positive(message = "Return quantity must be positive")
    int quantity
) {}
