package com.example.commerce.dto;

import com.example.commerce.entity.Product;

public record InventoryItemDTO(
    Long id, Long productId, String name, String sku, String size, String color, int stockQuantity,
    Integer reorderPoint
) {
    public InventoryItemDTO(Product product) {
        this(
            product.getId(),
            product.getParentProduct() == null ? product.getId() : product.getParentProduct().getId(),
            product.getParentProduct() == null ? product.getName() : product.getParentProduct().getName(),
            product.getSku(), product.getVariantSize(), product.getVariantColor(), product.getStockQuantity(),
            product.getReorderPoint()
        );
    }
}
