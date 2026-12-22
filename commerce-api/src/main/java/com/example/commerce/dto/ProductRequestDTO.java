package com.example.commerce.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import org.hibernate.validator.constraints.URL;

public record ProductRequestDTO(
    @NotBlank(message = "SKU is required")
    @Size(max = 64, message = "SKU must be at most 64 characters")
    String sku,

    @NotBlank(message = "Name is required")
    @Size(max = 255, message = "Name must be at most 255 characters")
    String name,

    @NotNull(message = "Price is required")
    @PositiveOrZero(message = "Price must be zero or greater")
    BigDecimal price,

    @PositiveOrZero(message = "Stock quantity must be zero or greater")
    int stockQuantity,

    @Size(max = 5000, message = "Description must be at most 5000 characters")
    String description,

    @Size(max = 2048, message = "Image URL must be at most 2048 characters")
    @URL(regexp = "(?i)(?:https?://\\S+)?", message = "Image URL must be an HTTP or HTTPS URL")
    String imageUrl,

    @Positive Long categoryId,
    Boolean clearCategory
) {
    public ProductRequestDTO(String sku, String name, BigDecimal price, int stockQuantity) {
        this(sku, name, price, stockQuantity, null, null, null, null);
    }
}