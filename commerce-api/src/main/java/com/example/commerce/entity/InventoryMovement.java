package com.example.commerce.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name = "inventory_movements")
public class InventoryMovement {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "product_id", nullable = false)
    private Long productId;
    @Column(nullable = false, length = 64)
    private String sku;
    @Column(name = "product_name", nullable = false)
    private String productName;
    @Column(name = "previous_stock", nullable = false)
    private int previousStock;
    @Column(name = "new_stock", nullable = false)
    private int newStock;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private InventoryMovementReason reason;
    @Column(name = "order_id")
    private Long orderId;
    @Column(name = "order_number", length = 40)
    private String orderNumber;
    @Column(name = "purchase_order_id")
    private Long purchaseOrderId;
    @Column(name = "cycle_count_id")
    private Long cycleCountId;
    @Column(name = "purchase_order_receipt_id")
    private Long purchaseOrderReceiptId;
    @Column(length = 255)
    private String actor;
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected InventoryMovement() {}

    public InventoryMovement(Long productId, String sku, String productName, int previousStock, int newStock,
        InventoryMovementReason reason, Long orderId, String orderNumber, String actor) {
        this(productId, sku, productName, previousStock, newStock, reason, orderId, orderNumber, actor, null);
    }

    public InventoryMovement(Long productId, String sku, String productName, int previousStock, int newStock,
        InventoryMovementReason reason, Long orderId, String orderNumber, String actor, Long purchaseOrderId) {
        this.productId = productId;
        this.sku = sku;
        this.productName = productName;
        this.previousStock = previousStock;
        this.newStock = newStock;
        this.reason = reason;
        this.orderId = orderId;
        this.orderNumber = orderNumber;
        this.actor = actor;
        this.purchaseOrderId = purchaseOrderId;
    }

    @PrePersist
    void onCreate() { createdAt = Instant.now(); }

    public Long getId() { return id; }
    public Long getProductId() { return productId; }
    public String getSku() { return sku; }
    public String getProductName() { return productName; }
    public int getPreviousStock() { return previousStock; }
    public int getNewStock() { return newStock; }
    public InventoryMovementReason getReason() { return reason; }
    public Long getOrderId() { return orderId; }
    public String getOrderNumber() { return orderNumber; }
    public Long getPurchaseOrderId() { return purchaseOrderId; }
    public Long getCycleCountId() { return cycleCountId; }
    public void setCycleCountId(Long cycleCountId) { this.cycleCountId = cycleCountId; }
    public Long getPurchaseOrderReceiptId() { return purchaseOrderReceiptId; }
    public void setPurchaseOrderReceiptId(Long purchaseOrderReceiptId) { this.purchaseOrderReceiptId = purchaseOrderReceiptId; }
    public String getActor() { return actor; }
    public Instant getCreatedAt() { return createdAt; }
}
