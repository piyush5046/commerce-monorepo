package com.example.commerce.dto;

import jakarta.validation.constraints.NotNull;

public record WishlistRegistryClosureRequestDTO(@NotNull Boolean closed) {}
