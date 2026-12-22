package com.example.commerce.dto;

import java.math.BigDecimal;

public record ShippingOptionQuoteDTO(
    String code,
    String label,
    BigDecimal shippingAmount,
    BigDecimal taxAmount,
    BigDecimal taxRate,
    BigDecimal totalAmount
) {}
