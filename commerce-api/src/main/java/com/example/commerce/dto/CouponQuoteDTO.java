package com.example.commerce.dto;

import com.example.commerce.entity.CouponType;
import java.math.BigDecimal;

public record CouponQuoteDTO(
    String code,
    CouponType type,
    BigDecimal subtotal,
    BigDecimal discountAmount,
    BigDecimal totalAmount
) {}
