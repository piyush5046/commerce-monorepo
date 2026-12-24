package com.example.commerce.service;

import com.example.commerce.entity.Order;
import com.example.commerce.entity.InventoryMovementReason;
import com.example.commerce.entity.OrderStatus;
import com.example.commerce.exception.InvalidOrderStatusException;
import com.example.commerce.repository.OrderRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class OrderCancellationFinalizer {

    private final OrderRepository orderRepository;
    private final NotificationOutboxService notificationOutboxService;
    private final StockAlertService stockAlertService;
    private final InventoryMovementService movements;
    private final OrderActivityService activity;
    private final GiftRegistryPurchaseService giftRegistryPurchases;

    public OrderCancellationFinalizer(
        OrderRepository orderRepository,
        NotificationOutboxService notificationOutboxService,
        StockAlertService stockAlertService,
        InventoryMovementService movements,
        OrderActivityService activity,
        GiftRegistryPurchaseService giftRegistryPurchases
    ) {
        this.orderRepository = orderRepository;
        this.notificationOutboxService = notificationOutboxService;
        this.stockAlertService = stockAlertService;
        this.movements = movements;
        this.activity = activity;
        this.giftRegistryPurchases = giftRegistryPurchases;
    }

    @Transactional
    public void cancelAndRestoreStock(Long orderId, String actor) {
        Order order = orderRepository.findByIdForUpdate(orderId)
            .orElseThrow(() -> new InvalidOrderStatusException("Order no longer exists."));
        if (order.getStatus() == OrderStatus.CANCELLED) return;
        if (order.getStatus() != OrderStatus.PENDING && order.getStatus() != OrderStatus.CONFIRMED) {
            throw new InvalidOrderStatusException("Only unshipped orders can be cancelled.");
        }

        giftRegistryPurchases.releaseClaimsForOrder(orderId);
        order.setStatus(OrderStatus.CANCELLED);
        stockAlertService.lockProductsForRestock(order.getItems());
        var items = order.getItems().stream()
            .map(item -> java.util.Map.entry(item.getProduct().getId(), item.getQuantity()))
            .sorted(java.util.Map.Entry.comparingByKey()).toList();
        for (var item : items) {
            movements.restore(item.getKey(), item.getValue(), InventoryMovementReason.ORDER_CANCELLED, order, actor);
            stockAlertService.notifyBackInStock(item.getKey());
        }
        Order cancelledOrder = orderRepository.save(order);
        activity.record(cancelledOrder, "ORDER", "CANCELLED", actor);
        notificationOutboxService.enqueueOrderStatus(cancelledOrder, OrderStatus.CANCELLED);
    }
}
