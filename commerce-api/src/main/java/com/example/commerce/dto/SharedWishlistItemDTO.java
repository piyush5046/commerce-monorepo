package com.example.commerce.dto;

import com.example.commerce.entity.WishlistPriority;
import java.math.BigDecimal;

public record SharedWishlistItemDTO(
    Long productId,
    String sku,
    String name,
    BigDecimal price,
    int stockQuantity,
    int totalStock,
    boolean hasVariants,
    String imageUrl,
    boolean giftReserved,
    int giftDesiredQuantity,
    int giftReservedQuantity,
    int giftPurchasedQuantity,
    int giftRemainingQuantity,
    WishlistPriority priority,
    String giftNote,
    String giftCategory
) {}
