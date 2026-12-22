package com.example.commerce.controller;

import com.example.commerce.dto.CreateOrderRequestDTO;
import com.example.commerce.dto.OrderResponseDTO;
import com.example.commerce.dto.OrderSearchFilter;
import com.example.commerce.dto.UpdateOrderStatusRequestDTO;
import com.example.commerce.service.OrderService;
import com.example.commerce.service.OrderActivityService;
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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/orders")
@CrossOrigin(origins = "http://localhost:4200")
public class OrderController {

    private final OrderService orderService;
    private final OrderActivityService activityService;

    public OrderController(OrderService orderService, OrderActivityService activityService) {
        this.orderService = orderService;
        this.activityService = activityService;
    }

    @GetMapping
    public List<OrderResponseDTO> listOrders(Authentication auth) {
        return orderService.getAllOrders(auth);
    }

    @GetMapping("/search")
    public OrderService.OrderSearchPage searchOrders(Authentication auth,
        @RequestParam(defaultValue = "") String q,
        @RequestParam(defaultValue = "") String status,
        @RequestParam(defaultValue = "") String paymentStatus,
        @RequestParam(defaultValue = "") String from,
        @RequestParam(defaultValue = "") String to,
        @RequestParam(defaultValue = "0") int page,
        @RequestParam(defaultValue = "20") int size) {
        if (page < 0 || size < 1 || size > 100
            || (long) page * size > Integer.MAX_VALUE) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid order search or page");
        }
        return orderService.searchOrders(auth, OrderSearchFilter.parse(q, status, paymentStatus, from, to), page, size);
    }

    @GetMapping("/{id}")
    public OrderResponseDTO getOrder(@PathVariable Long id, Authentication auth) {
        return orderService.getOrderById(id, auth);
    }

    @GetMapping("/{id}/activity")
    public OrderActivityService.Timeline activity(@PathVariable Long id, Authentication auth,
        @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "50") int size) {
        if (page < 0 || size < 1 || size > 100) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid activity page or size");
        }
        return activityService.list(id, auth, page, size);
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
        return orderService.updateOrderStatus(id, request, auth);
    }
}