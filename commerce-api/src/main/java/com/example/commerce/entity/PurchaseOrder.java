package com.example.commerce.entity;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.hibernate.annotations.JdbcType;
import org.hibernate.type.descriptor.jdbc.LocalDateJdbcType;

@Entity
@Table(name = "purchase_orders")
public class PurchaseOrder {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(nullable = false, length = 200)
    private String supplier;
    @Column(name = "supplier_id", updatable = false)
    private Long supplierId;
    @Column(name = "cost_currency", length = 3, updatable = false)
    private String costCurrency;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private PurchaseOrderStatus status = PurchaseOrderStatus.OPEN;
    @Column(name = "created_by", nullable = false)
    private String createdBy;
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;
    @Column(name = "expected_arrival_date")
    private LocalDate expectedArrivalDate;
    @Column(name = "next_follow_up_date")
    // Preserve calendar dates across historical timezone offsets.
    @JdbcType(LocalDateJdbcType.class)
    private LocalDate nextFollowUpDate;
    @Column(name = "arrival_date_generation", nullable = false)
    private long arrivalDateGeneration;
    @Column(name = "follow_up_date_generation", nullable = false)
    private long followUpDateGeneration;
    @Column(name = "cancelled_by")
    private String cancelledBy;
    @Column(name = "cancelled_at")
    private Instant cancelledAt;
    @OneToMany(mappedBy = "purchaseOrder", cascade = CascadeType.ALL)
    @OrderBy("id ASC")
    private List<PurchaseOrderLine> lines = new ArrayList<>();

    protected PurchaseOrder() {}

    public PurchaseOrder(String supplier, String createdBy) {
        this(supplier, null, createdBy);
    }

    public PurchaseOrder(String supplier, Long supplierId, String createdBy) {
        this.supplier = supplier;
        this.supplierId = supplierId;
        this.createdBy = createdBy;
    }

    @PrePersist
    void onCreate() { createdAt = Instant.now(); }

    public void addLine(PurchaseOrderLine line) {
        lines.add(line);
        line.setPurchaseOrder(this);
    }

    public void refreshStatus() {
        status = lines.stream().allMatch(line -> line.getReceivedQuantity() == line.getOrderedQuantity())
            ? PurchaseOrderStatus.RECEIVED
            : lines.stream().allMatch(line -> line.getReceivedQuantity() == 0)
                ? PurchaseOrderStatus.OPEN : PurchaseOrderStatus.PARTIALLY_RECEIVED;
    }

    public void cancel(String actor) {
        status = PurchaseOrderStatus.CANCELLED;
        cancelledBy = actor;
        cancelledAt = Instant.now();
    }

    public boolean isOverdue(LocalDate today) {
        return (status == PurchaseOrderStatus.OPEN || status == PurchaseOrderStatus.PARTIALLY_RECEIVED)
            && expectedArrivalDate != null && expectedArrivalDate.isBefore(today);
    }

    public boolean isFollowUpDue(LocalDate today) {
        return (status == PurchaseOrderStatus.OPEN || status == PurchaseOrderStatus.PARTIALLY_RECEIVED)
            && nextFollowUpDate != null && !nextFollowUpDate.isAfter(today);
    }

    public Long getId() { return id; }
    public String getSupplier() { return supplier; }
    public Long getSupplierId() { return supplierId; }
    public String getCostCurrency() { return costCurrency; }
    public void setCostCurrency(String costCurrency) { this.costCurrency = costCurrency; }
    public PurchaseOrderStatus getStatus() { return status; }
    public String getCreatedBy() { return createdBy; }
    public Instant getCreatedAt() { return createdAt; }
    public LocalDate getExpectedArrivalDate() { return expectedArrivalDate; }
    public void setExpectedArrivalDate(LocalDate expectedArrivalDate) { this.expectedArrivalDate = expectedArrivalDate; }
    public LocalDate getNextFollowUpDate() { return nextFollowUpDate; }
    public void setNextFollowUpDate(LocalDate nextFollowUpDate) { this.nextFollowUpDate = nextFollowUpDate; }
    public long getArrivalDateGeneration() { return arrivalDateGeneration; }
    public void incrementArrivalDateGeneration() { arrivalDateGeneration = Math.addExact(arrivalDateGeneration, 1); }
    public long getFollowUpDateGeneration() { return followUpDateGeneration; }
    public void incrementFollowUpDateGeneration() { followUpDateGeneration = Math.addExact(followUpDateGeneration, 1); }
    public String getCancelledBy() { return cancelledBy; }
    public Instant getCancelledAt() { return cancelledAt; }
    public List<PurchaseOrderLine> getLines() { return lines; }
}
