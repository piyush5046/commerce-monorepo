package com.example.commerce.dto;

import java.time.Instant;

public record WishlistGiftPurchaseReportDTO(Long id, int quantity, Instant reportedAt) {}
