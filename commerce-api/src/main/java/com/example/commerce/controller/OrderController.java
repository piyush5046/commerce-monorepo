package com.example.commerce.controller;

import com.example.commerce.dto.CreateOrderRequestDTO;
import com.example.commerce.dto.OrderResponseDTO;
import com.example.commerce.service.OrderService;
import jakarta.validation.Valid;
import java.net.URI;
import java.security.Principal;
import java.util.List;
import org.springframework.http.ResponseEntity;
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
public class OrderController {

    private final OrderService orderService;

    public OrderController(OrderService orderService) {
        this.orderService = orderService;
    }

    @GetMapping
    public List<OrderResponseDTO> listOrders(Principal principal) {
        return orderService.getAllOrders(principal.getName());
    }

    @GetMapping("/{id}")
    public OrderResponseDTO getOrder(@PathVariable Long id, Principal principal) {
        return orderService.getOrderById(id, principal.getName());
    }

    @PostMapping
    public ResponseEntity<OrderResponseDTO> createOrder(
        @RequestHeader(name = "Idempotency-Key", required = false) String idempotencyKey,
        @Valid @RequestBody CreateOrderRequestDTO request,
        Principal principal
    ) {
        OrderResponseDTO created = orderService.createOrder(idempotencyKey, request, principal.getName());
        return ResponseEntity
            .created(URI.create("/api/orders/" + created.id()))
            .body(created);
    }

    @PostMapping("/{id}/cancel")
    public OrderResponseDTO cancelOrder(@PathVariable Long id, Principal principal) {
        return orderService.cancelOrder(id, principal.getName());
    }
}