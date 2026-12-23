package com.example.commerce.dto;

import java.math.BigDecimal;
import java.time.Instant;

public record ReturnExchangeResponseDTO(
    Long productId,
    String productName,
    String sku,
    String variantSize,
    String variantColor,
    Long productFamilyId,
    Long originalProductId,
    BigDecimal unitPrice,
    int quantity,
    String carrier,
    String trackingNumber,
    String trackingUrl,
    Instant shippedAt
) {}
