package com.example.commerce.dto;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Pattern;
import java.math.BigDecimal;
import java.util.List;

public record CreateOrderRequestDTO(
    @NotEmpty List<@Valid OrderItemRequestDTO> items,
    @NotNull Long shippingAddressId,
    @Size(max = 32) String couponCode,
    @Pattern(regexp = "(?i)STANDARD|EXPRESS") String shippingOptionCode,
    @DecimalMin("0.00") @Digits(integer = 10, fraction = 2) BigDecimal quotedTotalAmount,
    @Pattern(regexp = "[A-Z]{3}") String quotedCurrency
) {
    public CreateOrderRequestDTO(List<OrderItemRequestDTO> items, Long shippingAddressId) {
        this(items, shippingAddressId, null, null, null, null);
    }

    public CreateOrderRequestDTO(List<OrderItemRequestDTO> items, Long shippingAddressId, String couponCode) {
        this(items, shippingAddressId, couponCode, null, null, null);
    }

    public CreateOrderRequestDTO(
        List<OrderItemRequestDTO> items,
        Long shippingAddressId,
        String couponCode,
        BigDecimal quotedTotalAmount
    ) {
        this(items, shippingAddressId, couponCode, null, quotedTotalAmount, null);
    }
}