package com.example.commerce.dto;

import jakarta.validation.constraints.NotNull;

public record UpdateReturnExchangeRequestDTO(
    @NotNull(message = "A replacement product is required")
    Long productId
) {}
