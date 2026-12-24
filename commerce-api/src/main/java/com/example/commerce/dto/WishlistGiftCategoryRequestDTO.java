package com.example.commerce.dto;

import jakarta.validation.constraints.Size;

public record WishlistGiftCategoryRequestDTO(@Size(max = 80) String giftCategory) {}
