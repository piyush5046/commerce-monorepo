package com.example.commerce.service;

import com.example.commerce.entity.InventoryMovement;
import com.example.commerce.entity.InventoryMovementReason;
import com.example.commerce.entity.Order;
import com.example.commerce.entity.Product;
import com.example.commerce.exception.ResourceNotFoundException;
import com.example.commerce.repository.InventoryMovementRepository;
import com.example.commerce.repository.ProductRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class InventoryMovementService {
    private final InventoryMovementRepository movements;
    private final ProductRepository products;
    private final LowStockAlertService lowStockAlerts;

    public InventoryMovementService(InventoryMovementRepository movements, ProductRepository products,
                                    LowStockAlertService lowStockAlerts) {
        this.movements = movements;
        this.products = products;
        this.lowStockAlerts = lowStockAlerts;
    }

    @Transactional(readOnly = true)
    public Page<InventoryMovement> list(Long productId, Pageable pageable) {
        return productId == null ? movements.findAll(pageable) : movements.findByProductId(productId, pageable);
    }

    public static String actor(Authentication auth) {
        return auth != null && auth.isAuthenticated() && !(auth instanceof AnonymousAuthenticationToken)
            ? auth.getName() : null;
    }

    public static String currentActor() {
        return actor(SecurityContextHolder.getContext().getAuthentication());
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void record(Long productId, String sku, String name, int before, int after,
        InventoryMovementReason reason, Order order, String actor) {
        if (before == after) return;
        saveMovement(productId, sku, name, before, after, reason, order, actor);
        lowStockAlerts.stockChanged(productId, before, after);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void record(Product product, int before, InventoryMovementReason reason, Order order, String actor) {
        String name = product.getParentProduct() == null ? product.getName() : product.getParentProduct().getName();
        int after = product.getStockQuantity();
        if (before == after) return;
        saveMovement(product.getId(), product.getSku(), name, before, after, reason, order, actor);
        lowStockAlerts.stockChanged(product, before);
    }

    private void saveMovement(Long productId, String sku, String name, int before, int after,
                              InventoryMovementReason reason, Order order, String actor) {
        movements.save(new InventoryMovement(productId, sku, name, before, after, reason,
            order == null ? null : order.getId(), order == null ? null : order.getOrderNumber(), actor));
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void recordPurchaseReceipt(Product product, int before, Long purchaseOrderId, String actor) {
        String name = product.getParentProduct() == null ? product.getName() : product.getParentProduct().getName();
        movements.save(new InventoryMovement(product.getId(), product.getSku(), name, before,
            product.getStockQuantity(), InventoryMovementReason.PURCHASE_RECEIVED, null, null, actor, purchaseOrderId));
        lowStockAlerts.stockChanged(product, before);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void recordPurchaseReceiptReversal(Product product, int before, Long purchaseOrderId,
                                               Long receiptId, String actor) {
        String name = product.getParentProduct() == null ? product.getName() : product.getParentProduct().getName();
        InventoryMovement movement = new InventoryMovement(product.getId(), product.getSku(), name, before,
            product.getStockQuantity(), InventoryMovementReason.PURCHASE_RECEIPT_REVERSED, null, null, actor, purchaseOrderId);
        movement.setPurchaseOrderReceiptId(receiptId);
        movements.save(movement);
        lowStockAlerts.stockChanged(product, before);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void recordCycleCount(Product product, int before, Long cycleCountId, String actor) {
        int after = product.getStockQuantity();
        if (before == after) return;
        String name = product.getParentProduct() == null ? product.getName() : product.getParentProduct().getName();
        InventoryMovement movement = new InventoryMovement(product.getId(), product.getSku(), name, before,
            after, InventoryMovementReason.CYCLE_COUNT, null, null, actor);
        movement.setCycleCountId(cycleCountId);
        movements.save(movement);
        lowStockAlerts.stockChanged(product, before);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void restore(Long productId, int quantity, InventoryMovementReason reason, Order order, String actor) {
        Product product = products.findByIdForUpdate(productId)
            .orElseThrow(() -> new ResourceNotFoundException("Product not found with id: " + productId));
        int before = product.getStockQuantity();
        product.setStockQuantity(Math.addExact(before, quantity));
        record(product, before, reason, order, actor);
        products.flush();
    }
}
