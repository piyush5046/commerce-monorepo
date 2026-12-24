package com.example.commerce.dto;

public record WishlistGiftThankYouDTO(
    Long id,
    int quantity,
    boolean thanked,
    String note
) {}
