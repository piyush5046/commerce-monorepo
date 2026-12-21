package com.example.commerce.controller;

import com.example.commerce.dto.CouponActivationRequestDTO;
import com.example.commerce.dto.CouponCreateRequestDTO;
import com.example.commerce.dto.CouponResponseDTO;
import com.example.commerce.service.CouponService;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin/coupons")
@CrossOrigin(origins = "http://localhost:4200")
public class AdminCouponController {

    private final CouponService couponService;

    public AdminCouponController(CouponService couponService) {
        this.couponService = couponService;
    }

    @GetMapping
    public List<CouponResponseDTO> getCoupons() {
        return couponService.getCoupons();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public CouponResponseDTO createCoupon(@Valid @RequestBody CouponCreateRequestDTO request) {
        return couponService.createCoupon(request);
    }

    @PatchMapping("/{id}/active")
    public CouponResponseDTO setActive(
        @PathVariable Long id,
        @Valid @RequestBody CouponActivationRequestDTO request
    ) {
        return couponService.setActive(id, request.active());
    }
}
