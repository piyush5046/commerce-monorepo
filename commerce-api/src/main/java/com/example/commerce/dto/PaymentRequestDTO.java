package com.example.commerce.dto;

import jakarta.validation.constraints.NotBlank;

public record PaymentRequestDTO(
    @NotBlank(message = "Payment method is required")
    String paymentMethod
) {}
