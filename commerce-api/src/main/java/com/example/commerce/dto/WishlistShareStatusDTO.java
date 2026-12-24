package com.example.commerce.dto;

import java.time.LocalDate;

public record WishlistShareStatusDTO(
    boolean active,
    String eventName,
    LocalDate eventDate,
    String eventNote,
    boolean closed
) {
    public WishlistShareStatusDTO(
        boolean active,
        String eventName,
        LocalDate eventDate,
        String eventNote
    ) {
        this(active, eventName, eventDate, eventNote, false);
    }
}
