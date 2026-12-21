package com.example.commerce.dto;

import com.example.commerce.entity.OrderStatus;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public record OrderResponseDTO(
    Long id,
    String orderNumber,
    String idempotencyKey,
    OrderStatus status,
    BigDecimal totalAmount,
    Instant createdAt,
    List<OrderItemResponseDTO> items,
    ShippingAddressSnapshotDTO shippingAddress
) {}