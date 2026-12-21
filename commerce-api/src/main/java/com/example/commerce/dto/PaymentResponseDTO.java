package com.example.commerce.dto;

import com.example.commerce.entity.PaymentStatus;
import java.math.BigDecimal;
import java.time.Instant;

public record PaymentResponseDTO(
    Long id,
    Long orderId,
    PaymentStatus status,
    String paymentMethod,
    String providerReference,
    String checkoutUrl,
    String refundReference,
    BigDecimal amount,
    Instant createdAt
) {}
