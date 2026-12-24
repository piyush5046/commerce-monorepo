package com.example.commerce.dto;

import jakarta.validation.constraints.Min;

public record WishlistGiftReservationRequestDTO(@Min(1) Integer quantity) {}
