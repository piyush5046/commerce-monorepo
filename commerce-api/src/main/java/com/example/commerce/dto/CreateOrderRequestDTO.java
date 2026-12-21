package com.example.commerce.dto;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import jakarta.validation.Valid;
import java.util.List;

public record CreateOrderRequestDTO(
    @NotEmpty List<@Valid OrderItemRequestDTO> items,
    @NotNull Long shippingAddressId,
    @Size(max = 32) String couponCode
) {
    public CreateOrderRequestDTO(List<OrderItemRequestDTO> items, Long shippingAddressId) {
        this(items, shippingAddressId, null);
    }
}