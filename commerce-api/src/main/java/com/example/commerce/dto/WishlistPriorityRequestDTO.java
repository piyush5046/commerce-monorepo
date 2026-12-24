package com.example.commerce.dto;

import com.example.commerce.entity.WishlistPriority;
import jakarta.validation.constraints.NotNull;

public record WishlistPriorityRequestDTO(@NotNull WishlistPriority priority) {}
