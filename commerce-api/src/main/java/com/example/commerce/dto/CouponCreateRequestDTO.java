package com.example.commerce.dto;

import com.example.commerce.entity.CouponType;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Future;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;

public record CouponCreateRequestDTO(
    @NotBlank
    @Size(min = 3, max = 32)
    @Pattern(regexp = "[A-Za-z0-9_-]+")
    String code,
    @NotNull CouponType type,
    @NotNull @DecimalMin("0.01") @Digits(integer = 10, fraction = 2) BigDecimal value,
    @Future Instant expiresAt,
    @Positive Integer maxRedemptions
) {}
