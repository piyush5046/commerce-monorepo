package com.example.commerce.dto;

import java.math.BigDecimal;

public record ProductResponseDTO(
    Long id,
    String sku,
    String name,
    BigDecimal price,
    int stockQuantity,
    double averageRating,
    long reviewCount,
    String description,
    String imageUrl,
    CategoryResponseDTO category
) {}