package com.example.commerce.dto;

import java.time.LocalDate;
import java.util.List;

public record SharedWishlistResponseDTO(
    List<SharedWishlistItemDTO> items,
    String eventName,
    LocalDate eventDate,
    String eventNote,
    boolean closed
) {
    public SharedWishlistResponseDTO(
        List<SharedWishlistItemDTO> items,
        String eventName,
        LocalDate eventDate,
        String eventNote
    ) {
        this(items, eventName, eventDate, eventNote, false);
    }
}
