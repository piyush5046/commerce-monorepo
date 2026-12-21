package com.example.commerce.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record CartCheckoutRequestDTO(
    @NotNull Long shippingAddressId,
    @Size(max = 32) String couponCode
) {}
