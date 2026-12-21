package com.example.commerce.service;

import com.example.commerce.dto.CouponCreateRequestDTO;
import com.example.commerce.dto.CouponQuoteDTO;
import com.example.commerce.dto.CouponResponseDTO;
import com.example.commerce.entity.Coupon;
import com.example.commerce.entity.CouponType;
import com.example.commerce.exception.InvalidCouponException;
import com.example.commerce.exception.ResourceNotFoundException;
import com.example.commerce.repository.CouponRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class CouponService {

    private final CouponRepository couponRepository;

    public CouponService(CouponRepository couponRepository) {
        this.couponRepository = couponRepository;
    }

    public List<CouponResponseDTO> getCoupons() {
        return couponRepository.findAllByOrderByCreatedAtDesc().stream()
            .map(CouponResponseDTO::new)
            .toList();
    }

    @Transactional
    public CouponResponseDTO createCoupon(CouponCreateRequestDTO request) {
        String code = normalizeCode(request.code());
        if (couponRepository.existsByCodeIgnoreCase(code)) {
            throw new IllegalArgumentException("A coupon with this code already exists");
        }
        if (request.type() == CouponType.PERCENTAGE
            && request.value().compareTo(new BigDecimal("100")) > 0) {
            throw new InvalidCouponException("Percentage coupons cannot exceed 100%");
        }

        Coupon coupon = new Coupon();
        coupon.setCode(code);
        coupon.setType(request.type());
        coupon.setValue(request.value());
        coupon.setExpiresAt(request.expiresAt());
        coupon.setMaxRedemptions(request.maxRedemptions());
        return new CouponResponseDTO(couponRepository.save(coupon));
    }

    @Transactional
    public CouponResponseDTO setActive(Long id, boolean active) {
        Coupon coupon = couponRepository.findById(id)
            .orElseThrow(() -> new ResourceNotFoundException("Coupon not found with id: " + id));
        coupon.setActive(active);
        return new CouponResponseDTO(couponRepository.save(coupon));
    }

    public CouponQuoteDTO preview(String code, BigDecimal subtotal) {
        Coupon coupon = couponRepository.findByCodeIgnoreCase(normalizeCode(code))
            .orElseThrow(() -> new InvalidCouponException("Coupon code is invalid or unavailable"));
        return quote(coupon, subtotal);
    }

    @Transactional
    public CouponQuoteDTO redeem(String code, BigDecimal subtotal) {
        Coupon coupon = couponRepository.findByCodeForUpdate(normalizeCode(code))
            .orElseThrow(() -> new InvalidCouponException("Coupon code is invalid or unavailable"));
        CouponQuoteDTO quote = quote(coupon, subtotal);
        coupon.setRedemptionCount(coupon.getRedemptionCount() + 1);
        couponRepository.save(coupon);
        return quote;
    }

    private CouponQuoteDTO quote(Coupon coupon, BigDecimal subtotal) {
        if (!coupon.isActive()
            || (coupon.getExpiresAt() != null && !coupon.getExpiresAt().isAfter(Instant.now()))
            || (coupon.getMaxRedemptions() != null
                && coupon.getRedemptionCount() >= coupon.getMaxRedemptions())) {
            throw new InvalidCouponException("Coupon code is invalid or unavailable");
        }
        if (subtotal.signum() <= 0) {
            throw new InvalidCouponException("Coupon cannot be applied to an empty order total");
        }

        BigDecimal discount = coupon.getType() == CouponType.PERCENTAGE
            ? subtotal.multiply(coupon.getValue()).divide(new BigDecimal("100"), 2, RoundingMode.HALF_UP)
            : coupon.getValue().min(subtotal).setScale(2, RoundingMode.HALF_UP);
        if (discount.signum() <= 0) {
            throw new InvalidCouponException("Coupon does not discount this order");
        }
        return new CouponQuoteDTO(
            coupon.getCode(),
            coupon.getType(),
            subtotal.setScale(2, RoundingMode.HALF_UP),
            discount,
            subtotal.subtract(discount).setScale(2, RoundingMode.HALF_UP)
        );
    }

    private String normalizeCode(String code) {
        return code.trim().toUpperCase(Locale.ROOT);
    }
}
