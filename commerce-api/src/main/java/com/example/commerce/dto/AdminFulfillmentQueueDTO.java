package com.example.commerce.dto;

import java.time.Instant;
import java.util.List;

public record AdminFulfillmentQueueDTO(
    List<FulfillmentOrder> orders,
    int page,
    int size,
    long totalElements,
    int totalPages
) {
    public record FulfillmentOrder(
        Long id,
        String orderNumber,
        Instant createdAt,
        String shippingOptionCode,
        List<FulfillmentItem> items
    ) {}

    public record FulfillmentItem(
        Long id,
        String sku,
        String productName,
        String variantSize,
        String variantColor,
        int quantity,
        boolean packed
    ) {}
}
