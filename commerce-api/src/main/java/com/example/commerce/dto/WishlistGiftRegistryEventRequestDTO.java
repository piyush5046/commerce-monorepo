package com.example.commerce.dto;

import jakarta.validation.constraints.Size;
import java.time.LocalDate;

public record WishlistGiftRegistryEventRequestDTO(
    @Size(max = 120) String eventName,
    LocalDate eventDate,
    @Size(max = 500) String eventNote
) {}
