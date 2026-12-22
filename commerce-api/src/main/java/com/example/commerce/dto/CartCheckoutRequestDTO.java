package com.example.commerce.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Pattern;
import java.math.BigDecimal;

public record CartCheckoutRequestDTO(
    @NotNull Long shippingAddressId,
    @Size(max = 32) String couponCode,
    @Pattern(regexp = "(?i)STANDARD|EXPRESS") String shippingOptionCode,
    @DecimalMin("0.00") @Digits(integer = 10, fraction = 2) BigDecimal quotedTotalAmount,
    @Pattern(regexp = "[A-Z]{3}") String quotedCurrency
) {}
