package com.example.commerce.controller;

import com.example.commerce.dto.CreateOrderRequestDTO;
import com.example.commerce.dto.OrderResponseDTO;
import com.example.commerce.dto.UpdateOrderStatusRequestDTO;
import com.example.commerce.service.OrderService;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PatchMapping;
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
    public List<OrderResponseDTO> listOrders(Authentication auth) {
        return orderService.getAllOrders(auth);
    }

    @GetMapping("/{id}")
    public OrderResponseDTO getOrder(@PathVariable Long id, Authentication auth) {
        return orderService.getOrderById(id, auth);
    }

    @PostMapping
    public ResponseEntity<OrderResponseDTO> createOrder(
        Authentication auth,
        @RequestHeader(name = "Idempotency-Key", required = false) String idempotencyKey,
        @Valid @RequestBody CreateOrderRequestDTO request
    ) {
        OrderResponseDTO created = orderService.createOrder(auth, idempotencyKey, request);
        return ResponseEntity
            .created(URI.create("/api/orders/" + created.id()))
            .body(created);
    }

    @PostMapping("/{id}/cancel")
    public OrderResponseDTO cancelOrder(@PathVariable Long id, Authentication auth) {
        return orderService.cancelOrder(id, auth);
    }

    @PatchMapping("/{id}/status")
    public OrderResponseDTO updateOrderStatus(
        @PathVariable Long id,
        @Valid @RequestBody UpdateOrderStatusRequestDTO request,
        Authentication auth
    ) {
        return orderService.updateOrderStatus(id, request.status(), auth);
    }
}