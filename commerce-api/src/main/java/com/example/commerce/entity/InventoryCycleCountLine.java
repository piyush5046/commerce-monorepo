package com.example.commerce.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name = "inventory_cycle_count_lines")
public class InventoryCycleCountLine {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "cycle_count_id", nullable = false, updatable = false)
    private InventoryCycleCount cycleCount;
    @Column(name = "product_id", nullable = false, updatable = false)
    private Long productId;
    @Column(nullable = false, updatable = false, length = 64)
    private String sku;
    @Column(name = "product_name", nullable = false, updatable = false)
    private String productName;
    @Column(name = "variant_size", length = 64, updatable = false)
    private String variantSize;
    @Column(name = "variant_color", length = 64, updatable = false)
    private String variantColor;
    @Column(nullable = false)
    private long revision;
    @Column(name = "baseline_stock")
    private Integer baselineStock;
    @Column(name = "baseline_movement_id")
    private Long baselineMovementId;
    @Column(name = "started_at")
    private Instant startedAt;
    @Column(name = "started_by")
    private String startedBy;
    @Column(name = "counted_stock")
    private Integer countedStock;
    @Column(name = "counted_at")
    private Instant countedAt;
    @Column(name = "counted_by")
    private String countedBy;
    @Column(name = "applied_at")
    private Instant appliedAt;
    @Column(name = "applied_by")
    private String appliedBy;
    @Column(name = "adjustment_reason", length = 500)
    private String adjustmentReason;

    protected InventoryCycleCountLine() {}

    public InventoryCycleCountLine(Product product) {
        productId = product.getId();
        sku = product.getSku();
        productName = product.getParentProduct() == null ? product.getName() : product.getParentProduct().getName();
        variantSize = product.getVariantSize();
        variantColor = product.getVariantColor();
    }

    void setCycleCount(InventoryCycleCount cycleCount) { this.cycleCount = cycleCount; }

    public void start(int stock, Long movementId, String actor) {
        baselineStock = stock;
        baselineMovementId = movementId;
        startedBy = actor;
        startedAt = Instant.now();
        countedStock = null;
        countedBy = null;
        countedAt = null;
        revision++;
    }

    public void count(int stock, String actor) {
        countedStock = stock;
        countedBy = actor;
        countedAt = Instant.now();
        revision++;
    }

    public void apply(String actor, String reason) {
        appliedBy = actor;
        appliedAt = Instant.now();
        adjustmentReason = reason;
        revision++;
    }

    public Long getId() { return id; }
    public Long getProductId() { return productId; }
    public String getSku() { return sku; }
    public String getProductName() { return productName; }
    public String getVariantSize() { return variantSize; }
    public String getVariantColor() { return variantColor; }
    public long getRevision() { return revision; }
    public Integer getBaselineStock() { return baselineStock; }
    public Long getBaselineMovementId() { return baselineMovementId; }
    public Instant getStartedAt() { return startedAt; }
    public String getStartedBy() { return startedBy; }
    public Integer getCountedStock() { return countedStock; }
    public Instant getCountedAt() { return countedAt; }
    public String getCountedBy() { return countedBy; }
    public Instant getAppliedAt() { return appliedAt; }
    public String getAppliedBy() { return appliedBy; }
    public String getAdjustmentReason() { return adjustmentReason; }
}
