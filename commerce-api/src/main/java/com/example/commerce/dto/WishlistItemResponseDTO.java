package com.example.commerce.dto;

import com.example.commerce.entity.Product;
import com.example.commerce.entity.WishlistPriority;
import com.example.commerce.entity.WishlistItem;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public record WishlistItemResponseDTO(
    Long productId,
    String sku,
    String name,
    BigDecimal price,
    int stockQuantity,
    boolean notifyWhenAvailable,
    boolean notifyOnPriceDrop,
    boolean giftReserved,
    int giftDesiredQuantity,
    int giftReservedQuantity,
    int giftPurchasedQuantity,
    int giftRemainingQuantity,
    Instant addedAt,
    WishlistPriority priority,
    String giftNote,
    String giftCategory,
    List<WishlistGiftPurchaseReportDTO> giftPurchasedElsewhereReports,
    List<WishlistGiftThankYouDTO> giftThankYouEntries
) {
    public WishlistItemResponseDTO(
        WishlistItem item,
        boolean notifyWhenAvailable,
        boolean notifyOnPriceDrop,
        int giftReservedQuantity,
        int giftPurchasedQuantity,
        List<WishlistGiftPurchaseReportDTO> giftPurchasedElsewhereReports,
        List<WishlistGiftThankYouDTO> giftThankYouEntries,
        int totalStock
    ) {
        this(
            item.getProduct(),
            notifyWhenAvailable,
            notifyOnPriceDrop,
            item.getDesiredGiftQuantity(),
            giftReservedQuantity,
            giftPurchasedQuantity,
            item.getCreatedAt(),
            totalStock,
            item.getPriority(),
            item.getGiftNote(),
            item.getGiftCategory(),
            giftPurchasedElsewhereReports,
            giftThankYouEntries
        );
    }

    private WishlistItemResponseDTO(
        Product product,
        boolean notifyWhenAvailable,
        boolean notifyOnPriceDrop,
        int giftDesiredQuantity,
        int giftReservedQuantity,
        int giftPurchasedQuantity,
        Instant addedAt,
        int totalStock,
        WishlistPriority priority,
        String giftNote,
        String giftCategory,
        List<WishlistGiftPurchaseReportDTO> giftPurchasedElsewhereReports,
        List<WishlistGiftThankYouDTO> giftThankYouEntries
    ) {
        this(
            product.getId(),
            product.getSku(),
            product.getName(),
            product.getPrice(),
            totalStock,
            notifyWhenAvailable,
            notifyOnPriceDrop,
            giftReservedQuantity + giftPurchasedQuantity > 0,
            giftDesiredQuantity,
            giftReservedQuantity,
            giftPurchasedQuantity,
            Math.max(0, giftDesiredQuantity - giftReservedQuantity - giftPurchasedQuantity),
            addedAt,
            priority,
            giftNote,
            giftCategory,
            giftPurchasedElsewhereReports,
            giftThankYouEntries
        );
    }
}
