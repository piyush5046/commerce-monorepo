package com.example.commerce.dto;

import java.math.BigDecimal;
import java.util.List;

public record CheckoutQuoteDTO(
    BigDecimal subtotalAmount,
    BigDecimal discountAmount,
    BigDecimal shippingAmount,
    BigDecimal taxAmount,
    BigDecimal taxRate,
    String couponCode,
    BigDecimal totalAmount,
    String currency,
    String shippingOptionCode,
    List<ShippingOptionQuoteDTO> shippingOptions
) {}
