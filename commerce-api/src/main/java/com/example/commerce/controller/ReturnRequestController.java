package com.example.commerce.controller;

import com.example.commerce.dto.CreateReturnRequestDTO;
import com.example.commerce.dto.ReturnRequestResponseDTO;
import com.example.commerce.dto.UpdateReturnRequestDTO;
import com.example.commerce.dto.UpdateReturnExchangeRequestDTO;
import com.example.commerce.dto.UpdateReturnTrackingRequestDTO;
import com.example.commerce.service.ReturnRequestService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/orders/{orderId}/returns")
@CrossOrigin(origins = "http://localhost:4200")
public class ReturnRequestController {

    private final ReturnRequestService returnRequestService;

    public ReturnRequestController(ReturnRequestService returnRequestService) {
        this.returnRequestService = returnRequestService;
    }

    @PostMapping
    public ResponseEntity<ReturnRequestResponseDTO> requestReturn(
        @PathVariable Long orderId,
        @Valid @RequestBody CreateReturnRequestDTO request,
        Authentication auth
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
            .body(returnRequestService.requestReturn(orderId, request, auth));
    }

    @PatchMapping
    public ReturnRequestResponseDTO updateReturn(
        @PathVariable Long orderId,
        @Valid @RequestBody UpdateReturnRequestDTO request,
        Authentication auth
    ) {
        return returnRequestService.updateReturn(orderId, request, auth);
    }

    @PatchMapping("/{returnId}")
    public ReturnRequestResponseDTO updateReturn(
        @PathVariable Long orderId,
        @PathVariable Long returnId,
        @Valid @RequestBody UpdateReturnRequestDTO request,
        Authentication auth
    ) {
        return returnRequestService.updateReturn(orderId, returnId, request, auth);
    }

    @PatchMapping("/tracking")
    public ReturnRequestResponseDTO updateReturnTracking(
        @PathVariable Long orderId,
        @Valid @RequestBody UpdateReturnTrackingRequestDTO request,
        Authentication auth
    ) {
        return returnRequestService.updateTracking(orderId, request, auth);
    }

    @PatchMapping("/{returnId}/tracking")
    public ReturnRequestResponseDTO updateReturnTracking(
        @PathVariable Long orderId,
        @PathVariable Long returnId,
        @Valid @RequestBody UpdateReturnTrackingRequestDTO request,
        Authentication auth
    ) {
        return returnRequestService.updateTracking(orderId, returnId, request, auth);
    }

    @PostMapping("/{returnId}/tracking")
    public ReturnRequestResponseDTO submitReturnTracking(
        @PathVariable Long orderId,
        @PathVariable Long returnId,
        @Valid @RequestBody UpdateReturnTrackingRequestDTO request,
        Authentication auth
    ) {
        return returnRequestService.submitCustomerTracking(orderId, returnId, request, auth);
    }

    @PostMapping("/{returnId}/confirm-receipt")
    public ReturnRequestResponseDTO confirmReturnReceived(
        @PathVariable Long orderId,
        @PathVariable Long returnId,
        Authentication auth
    ) {
        return returnRequestService.confirmReturnReceived(orderId, returnId, auth);
    }

    @PostMapping("/receive")
    public ReturnRequestResponseDTO receiveAndInspect(
        @PathVariable Long orderId,
        Authentication auth
    ) {
        return returnRequestService.receiveAndInspect(orderId, auth);
    }

    @PostMapping("/{returnId}/receive")
    public ReturnRequestResponseDTO receiveAndInspect(
        @PathVariable Long orderId,
        @PathVariable Long returnId,
        Authentication auth
    ) {
        return returnRequestService.receiveAndInspect(orderId, returnId, auth);
    }

    @PatchMapping("/{returnId}/exchange")
    public ReturnRequestResponseDTO updateExchangeProduct(
        @PathVariable Long orderId,
        @PathVariable Long returnId,
        @Valid @RequestBody UpdateReturnExchangeRequestDTO request,
        Authentication auth
    ) {
        return returnRequestService.updateExchangeProduct(orderId, returnId, request, auth);
    }

    @PostMapping("/{returnId}/exchange/refund")
    public ReturnRequestResponseDTO refundExchangeInstead(
        @PathVariable Long orderId,
        @PathVariable Long returnId,
        Authentication auth
    ) {
        return returnRequestService.refundExchangeInstead(orderId, returnId, auth);
    }

    @PostMapping("/{returnId}/exchange/shipped")
    public ReturnRequestResponseDTO shipExchange(
        @PathVariable Long orderId,
        @PathVariable Long returnId,
        @Valid @RequestBody UpdateReturnTrackingRequestDTO request,
        Authentication auth
    ) {
        return returnRequestService.shipExchange(orderId, returnId, request, auth);
    }
}
