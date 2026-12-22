package com.example.commerce.dto;

import java.math.BigDecimal;

public record ShippingOptionDTO(
    String code,
    String label,
    BigDecimal shippingAmount
) {}
