package com.example.commerce.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name = "purchase_order_receipts")
public class PurchaseOrderReceipt {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "purchase_order_id", nullable = false)
    private PurchaseOrder purchaseOrder;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "line_id", nullable = false)
    private PurchaseOrderLine line;
    @Column(name = "request_key", nullable = false, length = 36)
    private String requestKey;
    @Column(name = "expected_received", nullable = false)
    private int expectedReceived;
    @Column(nullable = false)
    private int quantity;
    @Column(name = "received_by", nullable = false)
    private String receivedBy;
    @Column(name = "received_at", nullable = false, updatable = false)
    private Instant receivedAt;
    @Column(name = "reversed_by")
    private String reversedBy;
    @Column(name = "reversed_at")
    private Instant reversedAt;
    @Column(name = "reversal_reason", length = 500)
    private String reversalReason;

    protected PurchaseOrderReceipt() {}

    public PurchaseOrderReceipt(PurchaseOrder order, PurchaseOrderLine line, String requestKey,
                                int expectedReceived, int quantity, String receivedBy) {
        this.purchaseOrder = order;
        this.line = line;
        this.requestKey = requestKey;
        this.expectedReceived = expectedReceived;
        this.quantity = quantity;
        this.receivedBy = receivedBy;
    }

    @PrePersist
    void onCreate() { receivedAt = Instant.now(); }
    public Long getId() { return id; }
    public PurchaseOrderLine getLine() { return line; }
    public int getExpectedReceived() { return expectedReceived; }
    public int getQuantity() { return quantity; }
    public String getReceivedBy() { return receivedBy; }
    public Instant getReceivedAt() { return receivedAt; }
    public String getReversedBy() { return reversedBy; }
    public Instant getReversedAt() { return reversedAt; }
    public String getReversalReason() { return reversalReason; }
    public void reverse(String actor, String reason) {
        reversedBy = actor;
        reversedAt = Instant.now();
        reversalReason = reason;
    }
}
