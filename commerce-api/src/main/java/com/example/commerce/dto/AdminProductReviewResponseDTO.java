package com.example.commerce.dto;

import com.example.commerce.entity.ProductReviewStatus;
import java.time.Instant;

public record AdminProductReviewResponseDTO(
    Long id,
    Long productId,
    String productName,
    Long orderId,
    String orderNumber,
    int rating,
    String reviewText,
    ProductReviewStatus status,
    Instant createdAt,
    Instant moderatedAt
) {}
