package com.example.commerce.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

public record WishlistEventReminderSettingsRequestDTO(
    @NotNull Boolean enabled,
    @NotNull @Min(1) @Max(14) Integer daysBefore
) {}
