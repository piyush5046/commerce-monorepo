package com.example.commerce.dto;

import jakarta.validation.constraints.Positive;

public record CartItemRequestDTO(
    @Positive int quantity
) {}