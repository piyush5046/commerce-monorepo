package com.example.commerce.dto;

import com.example.commerce.entity.OrderStatus;
import com.example.commerce.entity.PaymentStatus;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public record OrderResponseDTO(
    Long id,
    String orderNumber,
    String idempotencyKey,
    OrderStatus status,
    PaymentStatus paymentStatus,
    String currency,
    BigDecimal subtotalAmount,
    BigDecimal discountAmount,
    BigDecimal shippingAmount,
    String shippingOptionCode,
    BigDecimal taxAmount,
    BigDecimal taxRate,
    String couponCode,
    BigDecimal totalAmount,
    Instant createdAt,
    String carrier,
    String trackingNumber,
    String trackingUrl,
    Instant estimatedDeliveryAt,
    Instant shippedAt,
    Instant deliveredAt,
    List<OrderItemResponseDTO> items,
    ShippingAddressSnapshotDTO shippingAddress,
    ReturnRequestResponseDTO returnRequest,
    List<ReturnRequestResponseDTO> returnRequests
) {}