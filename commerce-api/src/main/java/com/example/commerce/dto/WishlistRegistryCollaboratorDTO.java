package com.example.commerce.dto;

import java.time.Instant;

public record WishlistRegistryCollaboratorDTO(
    Long userId,
    String email,
    String displayName,
    String status,
    Instant invitedAt,
    Instant acceptedAt
) {}
