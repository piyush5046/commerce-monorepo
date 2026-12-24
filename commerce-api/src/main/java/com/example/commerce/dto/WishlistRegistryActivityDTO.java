package com.example.commerce.dto;

import java.time.Instant;

public record WishlistRegistryActivityDTO(
    Long id,
    String actorName,
    String action,
    String summary,
    Instant occurredAt
) {}
