package com.example.commerce.dto;

import java.math.BigDecimal;

public record OrderItemResponseDTO(
    Long id,
    Long productId,
    String skuSnapshot,
    String productNameSnapshot,
    int quantity,
    BigDecimal unitPriceSnapshot,
    BigDecimal lineTotal,
    boolean reviewSubmitted,
    String variantSizeSnapshot,
    String variantColorSnapshot,
    Long productFamilyId
) {}