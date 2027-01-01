package com.example.commerce.entity;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "inventory_cycle_counts")
public class InventoryCycleCount {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "created_by", nullable = false, updatable = false)
    private String createdBy;
    @Column(name = "request_key", nullable = false, updatable = false, length = 36)
    private String requestKey;
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;
    @Column(name = "closed_by")
    private String closedBy;
    @Column(name = "closed_at")
    private Instant closedAt;
    @OneToMany(mappedBy = "cycleCount", cascade = CascadeType.ALL)
    @OrderBy("id ASC")
    private List<InventoryCycleCountLine> lines = new ArrayList<>();

    protected InventoryCycleCount() {}

    public InventoryCycleCount(String actor, String requestKey) {
        this.createdBy = actor;
        this.requestKey = requestKey;
    }
    @PrePersist
    void onCreate() { createdAt = Instant.now(); }

    public void addLine(InventoryCycleCountLine line) {
        lines.add(line);
        line.setCycleCount(this);
    }

    public void close(String actor) {
        closedBy = actor;
        closedAt = Instant.now();
    }

    public Long getId() { return id; }
    public String getCreatedBy() { return createdBy; }
    public Instant getCreatedAt() { return createdAt; }
    public String getClosedBy() { return closedBy; }
    public Instant getClosedAt() { return closedAt; }
    public List<InventoryCycleCountLine> getLines() { return lines; }
}
