package com.example.commerce.dto;

import jakarta.validation.constraints.NotNull;

public record CartCheckoutRequestDTO(
    @NotNull Long shippingAddressId
) {}
