package com.example.commerce.dto;

import jakarta.validation.constraints.NotNull;

public record AbandonedCartPreferencesRequestDTO(
    @NotNull(message = "The abandoned-cart email preference is required")
    Boolean enabled
) {}
