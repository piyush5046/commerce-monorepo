package com.example.commerce.dto;

import jakarta.validation.constraints.Size;

public record WishlistGiftNoteRequestDTO(@Size(max = 500) String giftNote) {}
