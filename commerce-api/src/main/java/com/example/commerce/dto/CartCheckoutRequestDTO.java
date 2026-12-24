package com.example.commerce.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.NotBlank;
import java.util.List;
import java.math.BigDecimal;

public record CartCheckoutRequestDTO(
    @NotNull Long shippingAddressId,
    @Size(max = 32) String couponCode,
    @Pattern(regexp = "(?i)STANDARD|EXPRESS") String shippingOptionCode,
    @DecimalMin("0.00") @Digits(integer = 10, fraction = 2) BigDecimal quotedTotalAmount,
    @Pattern(regexp = "[A-Z]{3}") String quotedCurrency,
    @jakarta.validation.constraints.Size(max = 50)
    List<@NotBlank @jakarta.validation.constraints.Size(max = 128) String> giftReservationTokens
) {
    public CartCheckoutRequestDTO(
        Long shippingAddressId,
        String couponCode,
        String shippingOptionCode,
        BigDecimal quotedTotalAmount,
        String quotedCurrency
    ) {
        this(shippingAddressId, couponCode, shippingOptionCode, quotedTotalAmount, quotedCurrency, List.of());
    }
}
