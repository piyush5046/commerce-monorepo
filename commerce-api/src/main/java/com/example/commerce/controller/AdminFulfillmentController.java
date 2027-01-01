package com.example.commerce.controller;

import com.example.commerce.dto.AdminFulfillmentQueueDTO;
import com.example.commerce.dto.AdminFulfillmentQueueDTO.FulfillmentOrder;
import com.example.commerce.dto.UpdatePackingItemDTO;
import com.example.commerce.service.AdminFulfillmentService;
import jakarta.validation.Valid;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/admin/orders/fulfillment")
@CrossOrigin(origins = "http://localhost:4200")
public class AdminFulfillmentController {
    private final AdminFulfillmentService fulfillment;

    public AdminFulfillmentController(AdminFulfillmentService fulfillment) {
        this.fulfillment = fulfillment;
    }

    @GetMapping
    public AdminFulfillmentQueueDTO list(
        @RequestParam(defaultValue = "0") int page,
        @RequestParam(defaultValue = "20") int size,
        Authentication auth
    ) {
        if (page < 0 || size < 1 || size > 100 || (long) page * size > Integer.MAX_VALUE) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid fulfillment queue page.");
        }
        return fulfillment.list(
            PageRequest.of(page, size, Sort.by(Sort.Order.asc("createdAt"), Sort.Order.asc("id"))), auth
        );
    }

    @PutMapping("/{orderId}/items/{itemId}")
    public FulfillmentOrder updateItem(
        @PathVariable Long orderId,
        @PathVariable Long itemId,
        @Valid @RequestBody UpdatePackingItemDTO request,
        Authentication auth
    ) {
        return fulfillment.updateItem(orderId, itemId, request, auth);
    }
}
