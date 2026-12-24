package com.example.commerce.dto;

import java.time.Instant;

public record WishlistGiftReservationTokenDTO(String token, int quantity, Instant expiresAt) {}
