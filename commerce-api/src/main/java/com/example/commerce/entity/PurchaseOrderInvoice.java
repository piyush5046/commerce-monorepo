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
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.hibernate.annotations.JdbcType;
import org.hibernate.type.descriptor.jdbc.LocalDateJdbcType;

@Entity
@Table(name = "purchase_order_invoices")
public class PurchaseOrderInvoice {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "purchase_order_id", nullable = false)
    private PurchaseOrder purchaseOrder;
    @Column(name = "request_key", nullable = false, length = 36, updatable = false)
    private String requestKey;
    @Column(name = "invoice_number", nullable = false, length = 100, updatable = false)
    private String invoiceNumber;
    @Column(name = "active_number_key", length = 100)
    private String activeNumberKey;
    @Column(name = "invoice_date", nullable = false, updatable = false)
    @JdbcType(LocalDateJdbcType.class)
    private LocalDate invoiceDate;
    @Column(nullable = false, length = 3, updatable = false)
    private String currency;
    @Column(name = "recorded_by", nullable = false, updatable = false)
    private String recordedBy;
    @Column(name = "recorded_at", nullable = false, updatable = false)
    private Instant recordedAt;
    @Column(name = "voided_by")
    private String voidedBy;
    @Column(name = "voided_at")
    private Instant voidedAt;
    @Column(name = "void_reason", length = 500)
    private String voidReason;
    @OneToMany(mappedBy = "invoice", cascade = CascadeType.ALL)
    @OrderBy("id ASC")
    private List<PurchaseOrderInvoiceLine> lines = new ArrayList<>();

    protected PurchaseOrderInvoice() {}

    public PurchaseOrderInvoice(PurchaseOrder order, String requestKey, String invoiceNumber, String numberKey,
                                LocalDate invoiceDate, String currency, String recordedBy) {
        this.purchaseOrder = order;
        this.requestKey = requestKey;
        this.invoiceNumber = invoiceNumber;
        this.activeNumberKey = numberKey;
        this.invoiceDate = invoiceDate;
        this.currency = currency;
        this.recordedBy = recordedBy;
    }

    @PrePersist
    void onCreate() { recordedAt = Instant.now(); }

    public void addLine(PurchaseOrderInvoiceLine line) {
        lines.add(line);
        line.setInvoice(this);
    }

    public void voidInvoice(String actor, String reason) {
        activeNumberKey = null;
        voidedBy = actor;
        voidedAt = Instant.now();
        voidReason = reason;
    }

    public Long getId() { return id; }
    public PurchaseOrder getPurchaseOrder() { return purchaseOrder; }
    public String getRequestKey() { return requestKey; }
    public String getInvoiceNumber() { return invoiceNumber; }
    public LocalDate getInvoiceDate() { return invoiceDate; }
    public String getCurrency() { return currency; }
    public String getRecordedBy() { return recordedBy; }
    public Instant getRecordedAt() { return recordedAt; }
    public String getVoidedBy() { return voidedBy; }
    public Instant getVoidedAt() { return voidedAt; }
    public String getVoidReason() { return voidReason; }
    public List<PurchaseOrderInvoiceLine> getLines() { return lines; }
}
