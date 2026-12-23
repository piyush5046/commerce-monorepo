package com.example.commerce.dto;

public record ShipmentNotificationPreferencesResponseDTO(
    boolean outForDeliveryEmails,
    boolean deliveryExceptionEmails,
    boolean deliveryExceptionResolutionEmails,
    boolean estimatedDeliveryEmails
) {}
