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

    protected PurchaseOrderLine() {}

    public PurchaseOrderLine(Product product, int quantity) {
        productId = product.getId();
        sku = product.getSku();
        productName = product.getParentProduct() == null ? product.getName() : product.getParentProduct().getName();
        variantSize = product.getVariantSize();
        variantColor = product.getVariantColor();
        orderedQuantity = quantity;
    }

    void setPurchaseOrder(PurchaseOrder order) { purchaseOrder = order; }
    public void receive(int quantity) { receivedQuantity = Math.addExact(receivedQuantity, quantity); }
    public Long getId() { return id; }
    public Long getProductId() { return productId; }
    public String getSku() { return sku; }
    public String getProductName() { return productName; }
    public String getVariantSize() { return variantSize; }
    public String getVariantColor() { return variantColor; }
    public int getOrderedQuantity() { return orderedQuantity; }
    public int getReceivedQuantity() { return receivedQuantity; }
}
