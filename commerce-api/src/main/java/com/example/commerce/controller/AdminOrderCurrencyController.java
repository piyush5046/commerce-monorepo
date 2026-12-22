package com.example.commerce.controller;

import com.example.commerce.config.StoreCurrency;
import com.example.commerce.exception.ResourceNotFoundException;
import com.example.commerce.repository.OrderRepository;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/admin/orders")
@CrossOrigin(origins = "http://localhost:4200")
public class AdminOrderCurrencyController {
    private final OrderRepository orders;

    public AdminOrderCurrencyController(OrderRepository orders) { this.orders = orders; }

    @PutMapping("/{id}/currency")
    @Transactional
    public CurrencyResponse reconcile(@PathVariable Long id, @Valid @RequestBody Reconciliation request,
        Authentication auth) {
        String code;
        try {
            code = StoreCurrency.normalize(request.currency());
        } catch (IllegalArgumentException error) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid or unsupported currency");
        }
        var order = orders.findByIdForUpdate(id)
            .orElseThrow(() -> new ResourceNotFoundException("Order not found with id: " + id));
        if (order.getCurrency() != null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Order currency is already recorded.");
        }
        order.setCurrency(code);
        order.setCurrencyReconciledBy(auth.getName());
        order.setCurrencyReconciledAt(Instant.now());
        order.setCurrencyReconciliationNote(request.evidence().trim());
        return new CurrencyResponse(order.getId(), code);
    }

    public record Reconciliation(
        @NotBlank String currency,
        @NotBlank @Size(max = 500) String evidence,
        @NotNull @AssertTrue Boolean confirmed
    ) {}
    public record CurrencyResponse(Long orderId, String currency) {}
}
