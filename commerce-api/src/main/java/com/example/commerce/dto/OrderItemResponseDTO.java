package com.example.commerce.dto;

import java.math.BigDecimal;

public record OrderItemResponseDTO(
    Long productId,
    String skuSnapshot,
    String productNameSnapshot,
    int quantity,
    BigDecimal unitPriceSnapshot,
    BigDecimal lineTotal
) {}