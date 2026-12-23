package com.example.commerce.dto;

import jakarta.validation.constraints.NotNull;

public record ShipmentNotificationPreferencesRequestDTO(
    @NotNull Boolean outForDeliveryEmails,
    @NotNull Boolean deliveryExceptionEmails,
    Boolean deliveryExceptionResolutionEmails,
    Boolean estimatedDeliveryEmails
) {}
