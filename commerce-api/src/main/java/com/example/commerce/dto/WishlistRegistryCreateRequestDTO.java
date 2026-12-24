package com.example.commerce.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record WishlistRegistryCreateRequestDTO(
    @NotBlank @Size(max = 80) String name
) {}
