package com.example.commerce.dto;

import com.example.commerce.entity.Role;
import java.time.Instant;

public record AccountProfileResponseDTO(
    String email,
    String displayName,
    Role role,
    Instant createdAt,
    boolean emailVerified
) {}
