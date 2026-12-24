package com.example.commerce.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record WishlistRegistryInviteRequestDTO(
    @NotBlank @Email @Size(max = 255) String email
) {}
