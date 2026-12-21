package com.example.commerce.dto;

import jakarta.validation.constraints.NotNull;

public record CouponActivationRequestDTO(@NotNull Boolean active) {}
