package com.example.commerce.dto;

import jakarta.validation.constraints.Min;

public record WishlistGiftQuantityRequestDTO(@Min(1) int desiredQuantity) {}
