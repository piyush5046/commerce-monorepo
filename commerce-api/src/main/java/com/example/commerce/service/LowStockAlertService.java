package com.example.commerce.service;

import com.example.commerce.entity.Product;
import com.example.commerce.entity.Role;
import com.example.commerce.exception.ResourceNotFoundException;
import com.example.commerce.repository.ProductRepository;
import com.example.commerce.repository.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class LowStockAlertService {
    private final ProductRepository products;
    private final UserRepository users;
    private final NotificationOutboxService notifications;

    public LowStockAlertService(ProductRepository products, UserRepository users,
                                NotificationOutboxService notifications) {
        this.products = products;
        this.users = users;
        this.notifications = notifications;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void stockChanged(Long productId, int before, int after) {
        Product product = products.findByIdForUpdate(productId)
            .orElseThrow(() -> new ResourceNotFoundException("Product not found with id: " + productId));
        if (product.getStockQuantity() != after) {
            throw new IllegalStateException("Inventory movement does not match current stock");
        }
        stockChanged(product, before);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void stockChanged(Product product, int before) {
        Integer point = product.getReorderPoint();
        if (point != null && before > point && product.getStockQuantity() <= point) {
            enqueue(product);
        }
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void reorderPointChanged(Product product, Integer previousPoint) {
        int stock = product.getStockQuantity();
        Integer point = product.getReorderPoint();
        if (point != null && stock <= point && (previousPoint == null || stock > previousPoint)) {
            enqueue(product);
        }
    }

    private void enqueue(Product product) {
        product.incrementLowStockAlertGeneration();
        for (var admin : users.findAllByRole(Role.ADMIN)) {
            notifications.enqueueLowStockAlert(product, admin);
        }
    }
}
