package com.example.commerce.dto;

import java.time.Instant;

public record WishlistRegistryInvitationDTO(
    Long id,
    Long registryId,
    String registryName,
    String ownerDisplayName,
    Instant invitedAt
) {}
