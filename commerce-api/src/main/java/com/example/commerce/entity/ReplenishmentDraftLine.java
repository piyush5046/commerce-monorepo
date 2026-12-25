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
import java.math.BigDecimal;

@Entity
@Table(name = "replenishment_draft_lines")
public class ReplenishmentDraftLine {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "draft_id", nullable = false)
    private ReplenishmentDraft draft;
    @Column(name = "product_id", nullable = false, updatable = false)
    private Long productId;
    @Column(nullable = false, length = 64, updatable = false)
    private String sku;
    @Column(name = "product_name", nullable = false, updatable = false)
    private String productName;
    @Column(name = "variant_size", length = 64, updatable = false)
    private String variantSize;
    @Column(name = "variant_color", length = 64, updatable = false)
    private String variantColor;
    @Column
    private Integer quantity;
    @Column(name = "unit_cost", precision = 12, scale = 2)
    private BigDecimal unitCost;

    protected ReplenishmentDraftLine() {}

    public ReplenishmentDraftLine(Long productId, String sku, String productName, String size, String color, Integer quantity) {
        this.productId = productId;
        this.sku = sku;
        this.productName = productName;
        variantSize = size;
        variantColor = color;
        this.quantity = quantity;
    }

    void setDraft(ReplenishmentDraft draft) { this.draft = draft; }
    public Long getProductId() { return productId; }
    public String getSku() { return sku; }
    public String getProductName() { return productName; }
    public String getVariantSize() { return variantSize; }
    public String getVariantColor() { return variantColor; }
    public Integer getQuantity() { return quantity; }
    public void setQuantity(Integer quantity) { this.quantity = quantity; }
    public BigDecimal getUnitCost() { return unitCost; }
    public void setUnitCost(BigDecimal unitCost) { this.unitCost = unitCost; }
}
