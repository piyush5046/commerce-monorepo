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
    boolean notifyOnPriceDrop,
    boolean giftReserved,
    Instant addedAt
) {
    public WishlistItemResponseDTO(
        WishlistItem item,
        boolean notifyWhenAvailable,
        boolean notifyOnPriceDrop,
        boolean giftReserved,
        int totalStock
    ) {
        this(
            item.getProduct(),
            notifyWhenAvailable,
            notifyOnPriceDrop,
            giftReserved,
            item.getCreatedAt(),
            totalStock
        );
    }

    private WishlistItemResponseDTO(
        Product product,
        boolean notifyWhenAvailable,
        boolean notifyOnPriceDrop,
        boolean giftReserved,
        Instant addedAt,
        int totalStock
    ) {
        this(
            product.getId(),
            product.getSku(),
            product.getName(),
            product.getPrice(),
            totalStock,
            notifyWhenAvailable,
            notifyOnPriceDrop,
            giftReserved,
            addedAt
        );
    }
}
