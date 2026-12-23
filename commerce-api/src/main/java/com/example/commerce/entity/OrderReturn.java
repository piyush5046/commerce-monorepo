package com.example.commerce.entity;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToMany;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "order_returns")
public class OrderReturn {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "order_id", nullable = false)
    private Order order;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "exchange_product_id")
    private Product exchangeProduct;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private ReturnStatus status = ReturnStatus.REQUESTED;

    @Column(nullable = false, length = 1000)
    private String reason;

    @Column(name = "refund_amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal refundAmount;

    @OneToMany(mappedBy = "orderReturn", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<OrderReturnItem> items = new ArrayList<>();

    @Column(name = "admin_note", length = 1000)
    private String adminNote;

    @Column(name = "return_carrier", length = 80)
    private String returnCarrier;

    @Column(name = "return_tracking_number", length = 120)
    private String returnTrackingNumber;

    @Column(name = "exchange_carrier", length = 80)
    private String exchangeCarrier;

    @Column(name = "exchange_tracking_number", length = 120)
    private String exchangeTrackingNumber;

    @Column(name = "requested_at", nullable = false, updatable = false)
    private Instant requestedAt;

    @Column(name = "reviewed_at")
    private Instant reviewedAt;

    @Column(name = "in_transit_at")
    private Instant inTransitAt;

    @Column(name = "received_at")
    private Instant receivedAt;

    @Column(name = "exchanged_at")
    private Instant exchangedAt;

    @Column(name = "completed_at")
    private Instant completedAt;

    @PrePersist
    void onCreate() {
        if (requestedAt == null) requestedAt = Instant.now();
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Order getOrder() { return order; }
    public void setOrder(Order order) { this.order = order; }
    public Product getExchangeProduct() { return exchangeProduct; }
    public void setExchangeProduct(Product exchangeProduct) { this.exchangeProduct = exchangeProduct; }
    public ReturnStatus getStatus() { return status; }
    public void setStatus(ReturnStatus status) { this.status = status; }
    public String getReason() { return reason; }
    public void setReason(String reason) { this.reason = reason; }
    public BigDecimal getRefundAmount() { return refundAmount; }
    public void setRefundAmount(BigDecimal refundAmount) { this.refundAmount = refundAmount; }
    public List<OrderReturnItem> getItems() { return items; }
    public void addItem(OrderReturnItem item) {
        items.add(item);
        item.setOrderReturn(this);
    }
    public String getAdminNote() { return adminNote; }
    public void setAdminNote(String adminNote) { this.adminNote = adminNote; }
    public String getReturnCarrier() { return returnCarrier; }
    public void setReturnCarrier(String returnCarrier) { this.returnCarrier = returnCarrier; }
    public String getReturnTrackingNumber() { return returnTrackingNumber; }
    public void setReturnTrackingNumber(String returnTrackingNumber) { this.returnTrackingNumber = returnTrackingNumber; }
    public Instant getRequestedAt() { return requestedAt; }
    public Instant getReviewedAt() { return reviewedAt; }
    public void setReviewedAt(Instant reviewedAt) { this.reviewedAt = reviewedAt; }
    public Instant getInTransitAt() { return inTransitAt; }
    public void setInTransitAt(Instant inTransitAt) { this.inTransitAt = inTransitAt; }
    public Instant getReceivedAt() { return receivedAt; }
    public void setReceivedAt(Instant receivedAt) { this.receivedAt = receivedAt; }
    public String getExchangeCarrier() { return exchangeCarrier; }
    public void setExchangeCarrier(String exchangeCarrier) { this.exchangeCarrier = exchangeCarrier; }
    public String getExchangeTrackingNumber() { return exchangeTrackingNumber; }
    public void setExchangeTrackingNumber(String exchangeTrackingNumber) {
        this.exchangeTrackingNumber = exchangeTrackingNumber;
    }
    public Instant getExchangedAt() { return exchangedAt; }
    public void setExchangedAt(Instant exchangedAt) { this.exchangedAt = exchangedAt; }
    public Instant getCompletedAt() { return completedAt; }
    public void setCompletedAt(Instant completedAt) { this.completedAt = completedAt; }
}
