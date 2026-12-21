package com.example.commerce.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CouponCodeRequestDTO(
    @NotBlank @Size(max = 32) String code
) {}
