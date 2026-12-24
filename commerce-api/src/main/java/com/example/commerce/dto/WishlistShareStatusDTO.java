package com.example.commerce.dto;

import java.time.LocalDate;

public record WishlistShareStatusDTO(
    boolean active,
    String eventName,
    LocalDate eventDate,
    String eventNote,
    boolean closed,
    boolean eventReminderEnabled,
    int eventReminderDaysBefore
) {
    public WishlistShareStatusDTO(
        boolean active,
        String eventName,
        LocalDate eventDate,
        String eventNote
    ) {
        this(active, eventName, eventDate, eventNote, false, true, 7);
    }

    public WishlistShareStatusDTO(
        boolean active,
        String eventName,
        LocalDate eventDate,
        String eventNote,
        boolean closed
    ) {
        this(active, eventName, eventDate, eventNote, closed, true, 7);
    }
}
