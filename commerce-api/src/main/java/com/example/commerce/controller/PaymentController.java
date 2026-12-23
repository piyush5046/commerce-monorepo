package com.example.commerce.controller;

import com.example.commerce.dto.PaymentRequestDTO;
import com.example.commerce.dto.PaymentResponseDTO;
import com.example.commerce.service.PaymentService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/orders")
@CrossOrigin(origins = "http://localhost:4200")
public class PaymentController {

    private final PaymentService paymentService;

    public PaymentController(PaymentService paymentService) {
        this.paymentService = paymentService;
    }

    @PostMapping("/{orderId}/payments")
    public ResponseEntity<PaymentResponseDTO> payOrder(
        @PathVariable Long orderId,
        @RequestHeader(name = "Idempotency-Key", required = false) String idempotencyKey,
        @Valid @RequestBody PaymentRequestDTO request,
        @RequestHeader(name = "X-Guest-Order-Token", required = false) String guestAccessToken,
        Authentication auth
    ) {
        PaymentResponseDTO payment = paymentService.payOrder(
            orderId,
            idempotencyKey,
            request.paymentMethod(),
            auth,
            guestAccessToken
        );
        return ResponseEntity.ok(payment);
    }

    @GetMapping("/{orderId}/payments")
    public PaymentResponseDTO getPayment(
        @PathVariable Long orderId,
        @RequestHeader(name = "X-Guest-Order-Token", required = false) String guestAccessToken,
        Authentication auth
    ) {
        return paymentService.getPayment(orderId, auth, guestAccessToken);
    }
}