package com.example.commerce.service;

import com.example.commerce.entity.Order;
import com.example.commerce.entity.OrderStatus;
import com.example.commerce.exception.InvalidOrderStatusException;
import com.example.commerce.repository.OrderRepository;
import com.example.commerce.repository.ProductRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class OrderCancellationFinalizer {

    private final OrderRepository orderRepository;
    private final ProductRepository productRepository;
    private final NotificationOutboxService notificationOutboxService;
    private final StockAlertService stockAlertService;

    public OrderCancellationFinalizer(
        OrderRepository orderRepository,
        ProductRepository productRepository,
        NotificationOutboxService notificationOutboxService,
        StockAlertService stockAlertService
    ) {
        this.orderRepository = orderRepository;
        this.productRepository = productRepository;
        this.notificationOutboxService = notificationOutboxService;
        this.stockAlertService = stockAlertService;
    }

    @Transactional
    public void cancelAndRestoreStock(Long orderId) {
        Order order = orderRepository.findByIdForUpdate(orderId)
            .orElseThrow(() -> new InvalidOrderStatusException("Order no longer exists."));
        if (order.getStatus() == OrderStatus.CANCELLED) return;
        if (order.getStatus() != OrderStatus.PENDING && order.getStatus() != OrderStatus.CONFIRMED) {
            throw new InvalidOrderStatusException("Only unshipped orders can be cancelled.");
        }

        order.setStatus(OrderStatus.CANCELLED);
        stockAlertService.lockProductsForRestock(order.getItems());
        var items = order.getItems().stream()
            .map(item -> java.util.Map.entry(item.getProduct().getId(), item.getQuantity()))
            .sorted(java.util.Map.Entry.comparingByKey()).toList();
        for (var item : items) {
            productRepository.restoreStock(item.getKey(), item.getValue());
            stockAlertService.notifyBackInStock(item.getKey());
        }
        Order cancelledOrder = orderRepository.save(order);
        notificationOutboxService.enqueueOrderStatus(cancelledOrder, OrderStatus.CANCELLED);
    }
}
