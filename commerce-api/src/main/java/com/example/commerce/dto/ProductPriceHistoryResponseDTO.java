package com.example.commerce.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public record ProductPriceHistoryResponseDTO(
    Long productId,
    String sku,
    BigDecimal currentPrice,
    BigDecimal lowestRecordedPrice,
    Instant trackingStartedAt,
    long totalRecords,
    boolean truncated,
    List<ProductPriceHistoryPointDTO> points
) {}
