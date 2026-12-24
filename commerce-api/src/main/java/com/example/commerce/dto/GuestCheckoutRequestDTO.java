package com.example.commerce.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.List;

public record GuestCheckoutRequestDTO(
    @Email @NotBlank @NotNull @Size(max = 255) String email,
    @NotNull @Valid ShippingAddressRequestDTO shippingAddress,
    @NotEmpty List<@Valid OrderItemRequestDTO> items,
    @Size(max = 32) String couponCode,
    @Pattern(regexp = "(?i)STANDARD|EXPRESS") String shippingOptionCode,
    @jakarta.validation.constraints.DecimalMin("0.00")
    @jakarta.validation.constraints.Digits(integer = 10, fraction = 2) BigDecimal quotedTotalAmount,
    @Pattern(regexp = "[A-Z]{3}") String quotedCurrency,
    @Size(max = 50) List<@NotBlank @Size(max = 128) String> giftReservationTokens
) {
    public GuestCheckoutRequestDTO(
        String email,
        ShippingAddressRequestDTO shippingAddress,
        List<OrderItemRequestDTO> items,
        String couponCode,
        String shippingOptionCode,
        BigDecimal quotedTotalAmount,
        String quotedCurrency
    ) {
        this(email, shippingAddress, items, couponCode, shippingOptionCode, quotedTotalAmount, quotedCurrency, List.of());
    }
}
