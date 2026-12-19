package com.example.commerce.service;

import com.example.commerce.dto.CreateOrderRequestDTO;
import com.example.commerce.dto.OrderItemRequestDTO;
import com.example.commerce.dto.OrderItemResponseDTO;
import com.example.commerce.dto.OrderResponseDTO;
import com.example.commerce.entity.Order;
import com.example.commerce.entity.OrderItem;
import com.example.commerce.entity.OrderStatus;
import com.example.commerce.entity.Product;
import com.example.commerce.exception.InsufficientStockException;
import com.example.commerce.exception.ResourceNotFoundException;
import com.example.commerce.repository.OrderRepository;
import com.example.commerce.repository.ProductRepository;
import com.example.commerce.repository.UserRepository;
import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class OrderService {

    private final OrderRepository orderRepository;
    private final ProductRepository productRepository;
    private final UserRepository userRepository;

    public OrderService(
        OrderRepository orderRepository,
        ProductRepository productRepository,
        UserRepository userRepository
    ) {
        this.orderRepository = orderRepository;
        this.productRepository = productRepository;
        this.userRepository = userRepository;
    }

    public List<OrderResponseDTO> getAllOrders(String email) {
        Long userId = findUserId(email);
        return orderRepository.findAllByUserIdOrderByCreatedAtDesc(userId).stream()
            .map(this::toResponseDTO)
            .toList();
    }

    public OrderResponseDTO getOrderById(Long id, String email) {
        Order order = orderRepository.findById(id)
            .orElseThrow(() -> new ResourceNotFoundException("Order not found with id: " + id));
        verifyOwnership(order, email);
        return toResponseDTO(order);
    }

    @Transactional
    public OrderResponseDTO createOrder(String idempotencyKey, CreateOrderRequestDTO request, String email) {
        var user = userRepository.findByEmailIgnoreCase(email)
            .orElseThrow(() -> new ResourceNotFoundException("User not found"));
        String normalizedKey = (idempotencyKey == null || idempotencyKey.isBlank())
            ? UUID.randomUUID().toString()
            : idempotencyKey.trim();

        var existing = orderRepository.findByUserIdAndIdempotencyKey(user.getId(), normalizedKey);
        if (existing.isPresent()) {
            return toResponseDTO(existing.get());
        }

        // Merge duplicate productIds in the same cart submission
        Map<Long, Integer> requestedQtyByProduct = new LinkedHashMap<>();
        for (OrderItemRequestDTO item : request.items()) {
            requestedQtyByProduct.merge(item.productId(), item.quantity(), Integer::sum);
        }

        Order order = new Order();
        order.setOrderNumber("ORD-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase());
        order.setIdempotencyKey(normalizedKey);
        order.setStatus(OrderStatus.CONFIRMED);
        order.setUser(user);

        BigDecimal total = BigDecimal.ZERO;

        for (Map.Entry<Long, Integer> entry : requestedQtyByProduct.entrySet()) {
            Long productId = entry.getKey();
            int qty = entry.getValue();

            Product product = productRepository.findById(productId)
                .orElseThrow(() -> new ResourceNotFoundException("Product not found with id: " + productId));

            int updatedRows = productRepository.decrementStockIfAvailable(productId, qty);
            if (updatedRows == 0) {
                throw new InsufficientStockException(
                    "Insufficient stock for SKU " + product.getSku() + " (requested " + qty + ")"
                );
            }

            BigDecimal unitPrice = product.getPrice();
            BigDecimal lineTotal = unitPrice.multiply(BigDecimal.valueOf(qty));

            OrderItem orderItem = new OrderItem();
            orderItem.setProduct(product);
            orderItem.setSkuSnapshot(product.getSku());
            orderItem.setProductNameSnapshot(product.getName());
            orderItem.setQuantity(qty);
            orderItem.setUnitPriceSnapshot(unitPrice);
            orderItem.setLineTotal(lineTotal);

            order.addItem(orderItem);
            total = total.add(lineTotal);
        }

        order.setTotalAmount(total);

        try {
            Order saved = orderRepository.saveAndFlush(order);
            return toResponseDTO(saved);
        } catch (DataIntegrityViolationException ex) {
            return orderRepository.findByUserIdAndIdempotencyKey(user.getId(), normalizedKey)
                .map(this::toResponseDTO)
                .orElseThrow(() -> ex);
        }
    }

    @Transactional
    public OrderResponseDTO cancelOrder(Long id, String email) {
        Order order = orderRepository.findById(id)
            .orElseThrow(() -> new ResourceNotFoundException("Order not found with id: " + id));
        verifyOwnership(order, email);

        if (order.getStatus() == OrderStatus.CONFIRMED) {
            // restoreStock clears the persistence context, so update the order first.
            order.setStatus(OrderStatus.CANCELLED);
            for (OrderItem item : order.getItems()) {
                productRepository.restoreStock(item.getProduct().getId(), item.getQuantity());
            }
        }

        return toResponseDTO(order);
    }

    private OrderResponseDTO toResponseDTO(Order order) {
        List<OrderItemResponseDTO> items = order.getItems().stream()
            .map(i -> new OrderItemResponseDTO(
                i.getProduct().getId(),
                i.getSkuSnapshot(),
                i.getProductNameSnapshot(),
                i.getQuantity(),
                i.getUnitPriceSnapshot(),
                i.getLineTotal()
            ))
            .toList();

        return new OrderResponseDTO(
            order.getId(),
            order.getOrderNumber(),
            order.getIdempotencyKey(),
            order.getStatus(),
            order.getTotalAmount(),
            order.getCreatedAt(),
            items
        );
    }

    private Long findUserId(String email) {
        return userRepository.findByEmailIgnoreCase(email)
            .map(user -> user.getId())
            .orElseThrow(() -> new ResourceNotFoundException("User not found"));
    }

    private void verifyOwnership(Order order, String email) {
        if (!order.getUser().getEmail().equalsIgnoreCase(email)) {
            throw new org.springframework.security.access.AccessDeniedException("You do not own this order");
        }
    }
}