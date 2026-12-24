package com.example.commerce.service;

import com.example.commerce.entity.OrderItem;
import com.example.commerce.entity.StockAlertSubscription;
import com.example.commerce.exception.ResourceNotFoundException;
import com.example.commerce.repository.ProductRepository;
import com.example.commerce.repository.StockAlertSubscriptionRepository;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class StockAlertService {

    private final StockAlertSubscriptionRepository subscriptionRepository;
    private final NotificationOutboxService notificationOutboxService;
    private final ProductRepository productRepository;

    public StockAlertService(
        StockAlertSubscriptionRepository subscriptionRepository,
        NotificationOutboxService notificationOutboxService,
        ProductRepository productRepository
    ) {
        this.subscriptionRepository = subscriptionRepository;
        this.notificationOutboxService = notificationOutboxService;
        this.productRepository = productRepository;
    }

    public void notifyBackInStock(Long productId) {
        var product = productRepository.findById(productId)
            .orElseThrow(() -> new ResourceNotFoundException("Product not found with id: " + productId));
        Long rootId = product.getParentProduct() == null ? productId : product.getParentProduct().getId();
        productRepository.findByIdForUpdate(rootId)
            .orElseThrow(() -> new ResourceNotFoundException("Product not found with id: " + rootId));
        if (product.getStockQuantity() <= 0) return;

        List<StockAlertSubscription> subscriptions = new ArrayList<>(
            subscriptionRepository.findActiveByProductIdForUpdate(rootId)
        );
        if (!rootId.equals(productId)) {
            subscriptions.addAll(subscriptionRepository.findActiveByProductIdForUpdate(productId));
        }
        for (var subscription : subscriptions) {
            notificationOutboxService.enqueueBackInStock(subscription);
            subscription.setActive(false);
        }
        subscriptionRepository.saveAll(subscriptions);
    }

    public void lockProductsForRestock(List<OrderItem> items) {
        lockProductsForRestock(items, null);
    }

    public void lockProductsForRestock(List<OrderItem> items, Long additionalProductId) {
        var productIds = new java.util.TreeSet<>(items.stream().map(OrderItem::getProduct)
            .map(product -> product.getParentProduct() == null ? product.getId() : product.getParentProduct().getId())
            .toList());
        if (additionalProductId != null) {
            Long rootId = productRepository.findRootId(additionalProductId)
                .orElseThrow(() -> new ResourceNotFoundException(
                    "Product not found with id: " + additionalProductId
                ));
            productIds.add(rootId);
        }
        productIds.forEach(id -> productRepository.findByIdForUpdate(id)
            .orElseThrow(() -> new ResourceNotFoundException("Product not found with id: " + id)));
    }
}
