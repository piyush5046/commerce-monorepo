package com.example.commerce.dto;

import com.example.commerce.entity.Product;
import com.example.commerce.entity.Supplier;
import java.math.BigInteger;

public record InventoryItemDTO(
    Long id, Long productId, String name, String sku, String size, String color, int stockQuantity,
    Integer reorderPoint, Integer replenishmentTarget, String incomingQuantity, Integer suggestedOrderQuantity,
    PreferredSupplier preferredSupplier
) {
    public InventoryItemDTO(Product product, BigInteger incoming) {
        this(
            product.getId(),
            product.getParentProduct() == null ? product.getId() : product.getParentProduct().getId(),
            product.getParentProduct() == null ? product.getName() : product.getParentProduct().getName(),
            product.getSku(), product.getVariantSize(), product.getVariantColor(), product.getStockQuantity(),
            product.getReorderPoint(), product.getReplenishmentTarget(), incoming.toString(),
            suggestion(product, incoming),
            product.getPreferredSupplier() == null ? null : new PreferredSupplier(product.getPreferredSupplier())
        );
    }

    public record PreferredSupplier(Long id, String name, boolean active) {
        public PreferredSupplier(Supplier supplier) {
            this(supplier.getId(), supplier.getName(), supplier.isActive());
        }
    }

    private static Integer suggestion(Product product, BigInteger incoming) {
        if (product.getReplenishmentTarget() == null) return null;
        return BigInteger.valueOf(product.getReplenishmentTarget())
            .subtract(BigInteger.valueOf(product.getStockQuantity())).subtract(incoming)
            .max(BigInteger.ZERO).intValueExact();
    }
}
