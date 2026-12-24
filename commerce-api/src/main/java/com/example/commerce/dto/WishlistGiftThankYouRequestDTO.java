package com.example.commerce.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record WishlistGiftThankYouRequestDTO(
    @NotNull Boolean thanked,
    @Size(max = 500) String note
) {}
