package com.example.commerce.dto;

import java.math.BigDecimal;
import java.time.Instant;

public record ProductPriceHistoryPointDTO(Long id, BigDecimal price, Instant recordedAt) {}
