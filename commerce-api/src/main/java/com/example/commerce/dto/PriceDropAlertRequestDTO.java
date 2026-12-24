package com.example.commerce.dto;

import jakarta.validation.constraints.NotNull;

public record PriceDropAlertRequestDTO(
    @NotNull Boolean notifyOnPriceDrop
) {}
