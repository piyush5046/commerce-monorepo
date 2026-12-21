package com.example.commerce.dto;

import java.util.List;

public record ProductReviewsResponseDTO(
    List<ProductReviewResponseDTO> reviews,
    long totalReviews
) {}
