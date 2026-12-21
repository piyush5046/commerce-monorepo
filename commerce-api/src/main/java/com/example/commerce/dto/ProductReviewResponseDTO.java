package com.example.commerce.dto;

import java.time.Instant;

public record ProductReviewResponseDTO(
    Long id,
    Long productId,
    int rating,
    String reviewText,
    boolean verifiedPurchase,
    Instant createdAt
) {}
