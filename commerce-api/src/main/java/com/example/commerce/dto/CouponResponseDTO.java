package com.example.commerce.dto;

import com.example.commerce.entity.Coupon;
import com.example.commerce.entity.CouponType;
import java.math.BigDecimal;
import java.time.Instant;

public record CouponResponseDTO(
    Long id,
    String code,
    CouponType type,
    BigDecimal value,
    Instant expiresAt,
    Integer maxRedemptions,
    int redemptionCount,
    boolean active,
    Instant createdAt
) {
    public CouponResponseDTO(Coupon coupon) {
        this(
            coupon.getId(),
            coupon.getCode(),
            coupon.getType(),
            coupon.getValue(),
            coupon.getExpiresAt(),
            coupon.getMaxRedemptions(),
            coupon.getRedemptionCount(),
            coupon.isActive(),
            coupon.getCreatedAt()
        );
    }
}
