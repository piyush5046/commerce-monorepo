package com.example.commerce.entity;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "replenishment_drafts")
public class ReplenishmentDraft {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "owner_id", nullable = false, updatable = false)
    private Long ownerId;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "supplier_id", nullable = false, updatable = false)
    private Supplier supplier;
    @Column(name = "cost_currency", length = 3)
    private String costCurrency;
    @Column(nullable = false)
    private long revision;
    @Column(name = "purchase_order_id")
    private Long purchaseOrderId;
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;
    @OneToMany(mappedBy = "draft", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("id ASC")
    private List<ReplenishmentDraftLine> lines = new ArrayList<>();

    protected ReplenishmentDraft() {}

    public ReplenishmentDraft(Long ownerId, Supplier supplier) {
        this.ownerId = ownerId;
        this.supplier = supplier;
    }

    @PrePersist
    void onCreate() { createdAt = updatedAt = Instant.now(); }

    public void addLine(ReplenishmentDraftLine line) {
        lines.add(line);
        line.setDraft(this);
    }

    public void edited() {
        revision = Math.addExact(revision, 1);
        updatedAt = Instant.now();
    }

    public void converted(Long orderId) {
        purchaseOrderId = orderId;
        updatedAt = Instant.now();
    }

    public Long getId() { return id; }
    public Supplier getSupplier() { return supplier; }
    public String getCostCurrency() { return costCurrency; }
    public void setCostCurrency(String costCurrency) { this.costCurrency = costCurrency; }
    public long getRevision() { return revision; }
    public Long getPurchaseOrderId() { return purchaseOrderId; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public List<ReplenishmentDraftLine> getLines() { return lines; }
}
