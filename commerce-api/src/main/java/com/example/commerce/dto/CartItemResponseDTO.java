package com.example.commerce.dto;

import java.math.BigDecimal;

public record CartItemResponseDTO(
    Long productId,
    String sku,
    String productName,
    BigDecimal unitPrice,
    int availableStock,
    int quantity,
    BigDecimal lineTotal,
    String variantSize,
    String variantColor
) {}