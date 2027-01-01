package com.example.commerce.dto;

import jakarta.validation.constraints.NotNull;

public record UpdatePackingItemDTO(@NotNull Boolean expectedPacked, @NotNull Boolean packed) {}
