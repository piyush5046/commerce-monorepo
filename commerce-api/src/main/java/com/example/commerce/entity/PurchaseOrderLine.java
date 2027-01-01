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
@Table(name = "purchase_order_lines")
public class PurchaseOrderLine {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "purchase_order_id", nullable = false)
    private PurchaseOrder purchaseOrder;
    @Column(name = "product_id", nullable = false)
    private Long productId;
    @Column(nullable = false, length = 64)
    private String sku;
    @Column(name = "product_name", nullable = false)
    private String productName;
    @Column(name = "variant_size", length = 64)
    private String variantSize;
    @Column(name = "variant_color", length = 64)
    private String variantColor;
    @Column(name = "ordered_quantity", nullable = false)
    private int orderedQuantity;
    @Column(name = "received_quantity", nullable = false)
    private int receivedQuantity;
    @Column(name = "unit_cost", precision = 12, scale = 2, updatable = false)
    private BigDecimal unitCost;

    protected PurchaseOrderLine() {}

    public PurchaseOrderLine(Product product, int quantity) {
        this(product, quantity, null);
    }

    public PurchaseOrderLine(Product product, int quantity, BigDecimal unitCost) {
        productId = product.getId();
        sku = product.getSku();
        productName = product.getParentProduct() == null ? product.getName() : product.getParentProduct().getName();
        variantSize = product.getVariantSize();
        variantColor = product.getVariantColor();
        orderedQuantity = quantity;
        this.unitCost = unitCost;
    }

    void setPurchaseOrder(PurchaseOrder order) { purchaseOrder = order; }
    public void receive(int quantity) { receivedQuantity = Math.addExact(receivedQuantity, quantity); }
    public void reverseReceipt(int quantity) { receivedQuantity = Math.subtractExact(receivedQuantity, quantity); }
    public Long getId() { return id; }
    public Long getProductId() { return productId; }
    public String getSku() { return sku; }
    public String getProductName() { return productName; }
    public String getVariantSize() { return variantSize; }
    public String getVariantColor() { return variantColor; }
    public int getOrderedQuantity() { return orderedQuantity; }
    public int getReceivedQuantity() { return receivedQuantity; }
    public BigDecimal getUnitCost() { return unitCost; }
}
