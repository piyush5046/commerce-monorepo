package com.example.commerce.controller;

import com.example.commerce.dto.CreateOrderRequestDTO;
import com.example.commerce.dto.OrderResponseDTO;
import com.example.commerce.dto.UpdateOrderStatusRequestDTO;
import com.example.commerce.entity.OrderStatus;
import com.example.commerce.entity.PaymentStatus;
import com.example.commerce.service.OrderService;
import com.example.commerce.service.OrderActivityService;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.List;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;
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
        if (q.length() > 40 || page < 0 || size < 1 || size > 100
            || (long) page * size > Integer.MAX_VALUE) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid order search or page");
        }
        OrderStatus orderStatus = parseStatus(status, OrderStatus.class);
        boolean noPayment = "NOT_PAID".equals(paymentStatus);
        PaymentStatus payment = noPayment ? null : parseStatus(paymentStatus, PaymentStatus.class);
        LocalDate start = parseDate(from);
        LocalDate end = parseDate(to);
        if (start != null && end != null && start.isAfter(end)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid order date range");
        }
        Instant startInstant = start == null ? null : start.atStartOfDay(ZoneOffset.UTC).toInstant();
        Instant endInstant = end == null ? null : end.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant();
        return orderService.searchOrders(auth, q, orderStatus, payment, noPayment, startInstant, endInstant, page, size);
    }

    private <T extends Enum<T>> T parseStatus(String value, Class<T> type) {
        if (value.isEmpty()) return null;
        try {
            return Enum.valueOf(type, value);
        } catch (IllegalArgumentException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid order or payment status");
        }
    }

    private LocalDate parseDate(String value) {
        if (value.isEmpty()) return null;
        if (!value.matches("\\d{4}-\\d{2}-\\d{2}")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Dates must use YYYY-MM-DD");
        }
        try {
            LocalDate date = LocalDate.parse(value);
            if (date.getYear() < 1 || date.getYear() > 9998) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid order date");
            }
            return date;
        } catch (DateTimeParseException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid order date");
        }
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