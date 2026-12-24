package com.example.commerce.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

public record GiftRegistrySettingsDTO(
    @NotNull @Min(1) @Max(720) Integer reservationHoldHours
) {}
