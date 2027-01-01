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
@Table(name = "purchase_order_invoice_lines")
public class PurchaseOrderInvoiceLine {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "invoice_id", nullable = false)
    private PurchaseOrderInvoice invoice;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "purchase_order_line_id", nullable = false, updatable = false)
    private PurchaseOrderLine orderLine;
    @Column(nullable = false, updatable = false)
    private int quantity;
    @Column(name = "unit_cost", nullable = false, precision = 12, scale = 2, updatable = false)
    private BigDecimal unitCost;

    protected PurchaseOrderInvoiceLine() {}

    public PurchaseOrderInvoiceLine(PurchaseOrderLine orderLine, int quantity, BigDecimal unitCost) {
        this.orderLine = orderLine;
        this.quantity = quantity;
        this.unitCost = unitCost;
    }

    void setInvoice(PurchaseOrderInvoice invoice) { this.invoice = invoice; }
    public PurchaseOrderLine getOrderLine() { return orderLine; }
    public int getQuantity() { return quantity; }
    public BigDecimal getUnitCost() { return unitCost; }
}
