package com.example.commerce.dto;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.Valid;
import java.util.List;

public record CreateOrderRequestDTO(
    @NotEmpty List<@Valid OrderItemRequestDTO> items,
    @NotNull Long shippingAddressId
) {}