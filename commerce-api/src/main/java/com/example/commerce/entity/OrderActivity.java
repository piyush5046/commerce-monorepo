package com.example.commerce.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name = "order_activity")
public class OrderActivity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "order_id", nullable = false, updatable = false)
    private Long orderId;
    @Column(nullable = false, length = 16, updatable = false)
    private String category;
    @Column(nullable = false, length = 32, updatable = false)
    private String status;
    @Column(length = 255, updatable = false)
    private String actor;
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected OrderActivity() {}

    public OrderActivity(Long orderId, String category, String status, String actor) {
        this.orderId = orderId;
        this.category = category;
        this.status = status;
        this.actor = actor;
    }

    @PrePersist
    void onCreate() { createdAt = Instant.now(); }

    public Long getId() { return id; }
    public String getCategory() { return category; }
    public String getStatus() { return status; }
    public String getActor() { return actor; }
    public Instant getCreatedAt() { return createdAt; }
}
