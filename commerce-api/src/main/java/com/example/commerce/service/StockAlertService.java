package com.example.commerce.service;

import com.example.commerce.entity.StockAlertSubscription;
import com.example.commerce.exception.ResourceNotFoundException;
import com.example.commerce.repository.ProductRepository;
import com.example.commerce.repository.StockAlertSubscriptionRepository;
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
        if (product.getStockQuantity() <= 0) return;

        List<StockAlertSubscription> subscriptions = subscriptionRepository
            .findActiveByProductIdForUpdate(productId);
        for (var subscription : subscriptions) {
            notificationOutboxService.enqueueBackInStock(subscription);
            subscription.setActive(false);
        }
        subscriptionRepository.saveAll(subscriptions);
    }
}
