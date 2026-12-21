package com.example.commerce.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ShippingAddressRequestDTO(
    @NotBlank @Size(max = 50) String label,
    @NotBlank @Size(max = 120) String recipientName,
    @NotBlank @Size(max = 40) String phone,
    @NotBlank @Size(max = 255) String addressLine1,
    @Size(max = 255) String addressLine2,
    @NotBlank @Size(max = 120) String city,
    @NotBlank @Size(max = 120) String region,
    @NotBlank @Size(max = 32) String postalCode,
    @NotBlank @Size(max = 120) String country,
    boolean defaultAddress
) {}
