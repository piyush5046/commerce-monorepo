package com.example.commerce.dto;

import com.example.commerce.entity.Product;
import com.example.commerce.entity.WishlistItem;
import java.math.BigDecimal;
import java.time.Instant;

public record WishlistItemResponseDTO(
    Long productId,
    String sku,
    String name,
    BigDecimal price,
    int stockQuantity,
    boolean notifyWhenAvailable,
    Instant addedAt
) {
    public WishlistItemResponseDTO(WishlistItem item, boolean notifyWhenAvailable) {
        this(item.getProduct(), notifyWhenAvailable, item.getCreatedAt());
    }

    private WishlistItemResponseDTO(
        Product product,
        boolean notifyWhenAvailable,
        Instant addedAt
    ) {
        this(
            product.getId(),
            product.getSku(),
            product.getName(),
            product.getPrice(),
            product.getStockQuantity(),
            notifyWhenAvailable,
            addedAt
        );
    }
}
