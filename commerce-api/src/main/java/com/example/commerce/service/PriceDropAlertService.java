package com.example.commerce.service;

import com.example.commerce.config.StoreCurrency;
import com.example.commerce.entity.PriceDropAlertSubscription;
import com.example.commerce.entity.Product;
import com.example.commerce.entity.User;
import com.example.commerce.repository.PriceDropAlertSubscriptionRepository;
import java.math.BigDecimal;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class PriceDropAlertService {

    private final PriceDropAlertSubscriptionRepository subscriptionRepository;
    private final NotificationOutboxService notificationOutboxService;
    private final StoreCurrency storeCurrency;

    public PriceDropAlertService(
        PriceDropAlertSubscriptionRepository subscriptionRepository,
        NotificationOutboxService notificationOutboxService,
        StoreCurrency storeCurrency
    ) {
        this.subscriptionRepository = subscriptionRepository;
        this.notificationOutboxService = notificationOutboxService;
        this.storeCurrency = storeCurrency;
    }

    public List<Long> activeProductIds(Long userId) {
        return subscriptionRepository.findActiveProductIdsByUserId(userId);
    }

    public boolean isActive(Long userId, Long productId) {
        return subscriptionRepository.findByUserIdAndProductId(userId, productId)
            .map(PriceDropAlertSubscription::isActive)
            .orElse(false);
    }

    public void cancelAlert(Long userId, Long productId) {
        subscriptionRepository.findByUserIdAndProductId(userId, productId).ifPresent(subscription -> {
            subscription.setActive(false);
            subscriptionRepository.save(subscription);
        });
    }

    public boolean setAlert(User user, Product product, boolean enabled) {
        PriceDropAlertSubscription subscription = subscriptionRepository
            .findByUserIdAndProductId(user.getId(), product.getId())
            .orElse(null);
        if (enabled) {
            if (subscription == null) {
                subscription = new PriceDropAlertSubscription();
                subscription.setUser(user);
                subscription.setProduct(product);
                subscription.setReferencePrice(product.getPrice());
                subscription.setActive(true);
            } else if (!subscription.isActive()) {
                subscription.setReferencePrice(product.getPrice());
                subscription.setNotificationGeneration(
                    Math.addExact(subscription.getNotificationGeneration(), 1)
                );
                subscription.setActive(true);
            }
        } else if (subscription != null) {
            subscription.setActive(false);
        }
        if (subscription != null) subscriptionRepository.save(subscription);
        return subscription != null && subscription.isActive();
    }

    public void notifyPriceDrop(Long productId, BigDecimal previousPrice, BigDecimal currentPrice) {
        if (currentPrice.compareTo(previousPrice) >= 0) return;
        List<PriceDropAlertSubscription> subscriptions =
            subscriptionRepository.findActiveByProductIdForUpdate(productId);
        for (PriceDropAlertSubscription subscription : subscriptions) {
            if (currentPrice.compareTo(subscription.getReferencePrice()) < 0) {
                notificationOutboxService.enqueuePriceDropAlert(
                    subscription,
                    previousPrice,
                    currentPrice,
                    storeCurrency.current()
                );
                subscription.setActive(false);
            }
        }
        subscriptionRepository.saveAll(subscriptions);
    }
}
