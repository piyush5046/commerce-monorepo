package com.example.commerce.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import jakarta.validation.constraints.Digits;
import java.math.BigDecimal;

public record ProductVariantRequestDTO(
    @NotBlank @Size(max = 64) String sku,
    @Size(max = 64) String size,
    @Size(max = 64) String color,
    @NotNull @PositiveOrZero @Digits(integer = 10, fraction = 2) BigDecimal price,
    @NotNull @PositiveOrZero Integer stockQuantity
) {}
