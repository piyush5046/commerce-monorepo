package com.example.commerce.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record ShipmentTrackingWebhookRequestDTO(
    @NotBlank @Size(max = 40) String orderNumber,
    @NotBlank @Size(max = 80) String carrier,
    @NotBlank @Size(max = 120) String trackingNumber,
    @NotNull ShipmentTrackingStatus status
) {}
