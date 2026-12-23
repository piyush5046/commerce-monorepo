package com.example.commerce.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record UpdateReturnTrackingRequestDTO(
    @NotBlank @Size(max = 80) String carrier,
    @NotBlank @Size(max = 120) String trackingNumber
) {}
