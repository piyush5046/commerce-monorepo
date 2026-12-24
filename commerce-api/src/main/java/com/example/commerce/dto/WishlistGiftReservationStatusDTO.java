package com.example.commerce.dto;

import java.time.Instant;

public record WishlistGiftReservationStatusDTO(
    Instant expiresAt,
    boolean available,
    boolean expired
) {}
