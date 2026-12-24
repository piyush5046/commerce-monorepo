package com.example.commerce.dto;

import java.time.LocalDate;

public record WishlistRegistryDTO(
    Long id,
    String name,
    boolean defaultRegistry,
    boolean shareActive,
    boolean closed,
    String eventName,
    LocalDate eventDate,
    String eventNote,
    boolean eventReminderEnabled,
    int eventReminderDaysBefore
) {}
