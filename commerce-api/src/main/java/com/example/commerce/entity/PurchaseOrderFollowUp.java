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
@Table(name = "purchase_order_follow_ups")
public class PurchaseOrderFollowUp {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "purchase_order_id", nullable = false)
    private PurchaseOrder purchaseOrder;
    @Column(name = "note_text", nullable = false, length = 2000, updatable = false)
    private String note;
    @Column(name = "recorded_by", nullable = false, updatable = false)
    private String recordedBy;
    @Column(name = "recorded_at", nullable = false, updatable = false)
    private Instant recordedAt;

    protected PurchaseOrderFollowUp() {}

    public PurchaseOrderFollowUp(PurchaseOrder order, String note, String recordedBy) {
        this.purchaseOrder = order;
        this.note = note;
        this.recordedBy = recordedBy;
    }

    @PrePersist
    void onCreate() { recordedAt = Instant.now(); }
    public Long getId() { return id; }
    public String getNote() { return note; }
    public String getRecordedBy() { return recordedBy; }
    public Instant getRecordedAt() { return recordedAt; }
}
