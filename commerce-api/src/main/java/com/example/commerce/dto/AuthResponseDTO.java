package com.example.commerce.dto;

import com.example.commerce.entity.Role;

public record AuthResponseDTO(
    String token,
    String email,
    Role role
) {}