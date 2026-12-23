package com.example.commerce.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name = "users")
public class User {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true)
    private String email;

    @Column(name = "display_name", nullable = false, length = 100)
    private String displayName = "";

    @Column(name = "password_hash", nullable = false)
    private String passwordHash;

    @Column(name = "token_version", nullable = false)
    private int tokenVersion;

    @Column(name = "email_verified", nullable = false)
    private boolean emailVerified;

    @Column(name = "out_for_delivery_email_enabled", nullable = false)
    private boolean outForDeliveryEmailEnabled = true;

    @Column(name = "delivery_exception_email_enabled", nullable = false)
    private boolean deliveryExceptionEmailEnabled = true;

    @Column(name = "delivery_exception_resolution_email_enabled", nullable = false)
    private boolean deliveryExceptionResolutionEmailEnabled = true;

    @Column(name = "estimated_delivery_email_enabled", nullable = false)
    private boolean estimatedDeliveryEmailEnabled = true;

    @Column(name = "abandoned_cart_email_enabled", nullable = false)
    private boolean abandonedCartEmailEnabled;

    @Column(name = "cart_updated_at")
    private Instant cartUpdatedAt;

    @Column(name = "cart_version", nullable = false)
    private long cartVersion;

    @Column(name = "last_cart_reminder_version", nullable = false)
    private long lastCartReminderVersion;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 24)
    private Role role = Role.CUSTOMER;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @PrePersist
    void onCreate() {
        if (createdAt == null) {
            createdAt = Instant.now();
        }
    }

    public Long getId() { return id; }
    public String getEmail() { return email; }
    public void setEmail(String email) { this.email = email; }
    public String getDisplayName() { return displayName; }
    public void setDisplayName(String displayName) { this.displayName = displayName; }
    public String getPasswordHash() { return passwordHash; }
    public void setPasswordHash(String passwordHash) { this.passwordHash = passwordHash; }
    public int getTokenVersion() { return tokenVersion; }
    public void incrementTokenVersion() { tokenVersion++; }
    public boolean isEmailVerified() { return emailVerified; }
    public void setEmailVerified(boolean emailVerified) { this.emailVerified = emailVerified; }
    public boolean isOutForDeliveryEmailEnabled() { return outForDeliveryEmailEnabled; }
    public void setOutForDeliveryEmailEnabled(boolean enabled) { this.outForDeliveryEmailEnabled = enabled; }
    public boolean isDeliveryExceptionEmailEnabled() { return deliveryExceptionEmailEnabled; }
    public void setDeliveryExceptionEmailEnabled(boolean enabled) { this.deliveryExceptionEmailEnabled = enabled; }
    public boolean isDeliveryExceptionResolutionEmailEnabled() { return deliveryExceptionResolutionEmailEnabled; }
    public void setDeliveryExceptionResolutionEmailEnabled(boolean enabled) {
        this.deliveryExceptionResolutionEmailEnabled = enabled;
    }
    public boolean isEstimatedDeliveryEmailEnabled() { return estimatedDeliveryEmailEnabled; }
    public void setEstimatedDeliveryEmailEnabled(boolean enabled) { this.estimatedDeliveryEmailEnabled = enabled; }
    public boolean isAbandonedCartEmailEnabled() { return abandonedCartEmailEnabled; }
    public void setAbandonedCartEmailEnabled(boolean enabled) { this.abandonedCartEmailEnabled = enabled; }
    public Instant getCartUpdatedAt() { return cartUpdatedAt; }
    public void setCartUpdatedAt(Instant cartUpdatedAt) { this.cartUpdatedAt = cartUpdatedAt; }
    public long getCartVersion() { return cartVersion; }
    public void incrementCartVersion() { cartVersion = Math.addExact(cartVersion, 1); }
    public long getLastCartReminderVersion() { return lastCartReminderVersion; }
    public void setLastCartReminderVersion(long lastCartReminderVersion) {
        this.lastCartReminderVersion = lastCartReminderVersion;
    }
    public Role getRole() { return role; }
    public void setRole(Role role) { this.role = role; }
    public Instant getCreatedAt() { return createdAt; }
}