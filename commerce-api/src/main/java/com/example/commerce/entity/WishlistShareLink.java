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
import jakarta.persistence.UniqueConstraint;
import java.time.Instant;
import java.time.LocalDate;

@Entity
@Table(
    name = "wishlist_share_links",
    uniqueConstraints = @UniqueConstraint(name = "uq_wishlist_share_token_hash", columnNames = "token_hash")
)
public class WishlistShareLink {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @Column(name = "registry_name", nullable = false, length = 80)
    private String registryName = "My Registry";

    @Column(name = "default_registry", nullable = false)
    private boolean defaultRegistry;

    @Column(name = "token_hash", nullable = false, length = 64)
    private String tokenHash;

    @Column(nullable = false)
    private boolean active = true;

    @Column(nullable = false)
    private boolean closed;

    @Column(name = "event_name", length = 120)
    private String eventName;

    @Column(name = "event_date")
    private LocalDate eventDate;

    @Column(name = "event_note", length = 500)
    private String eventNote;

    @Column(name = "event_reminder_queued_at")
    private Instant eventReminderQueuedAt;

    @Column(name = "event_reminder_enabled", nullable = false)
    private boolean eventReminderEnabled = true;

    @Column(name = "event_reminder_days_before", nullable = false)
    private int eventReminderDaysBefore = 7;

    @Column(name = "event_reminder_generation", nullable = false)
    private long eventReminderGeneration;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @PrePersist
    void onCreate() {
        if (createdAt == null) createdAt = Instant.now();
    }

    public Long getId() { return id; }
    public User getUser() { return user; }
    public void setUser(User user) { this.user = user; }
    public String getRegistryName() { return registryName; }
    public void setRegistryName(String registryName) { this.registryName = registryName; }
    public boolean isDefaultRegistry() { return defaultRegistry; }
    public void setDefaultRegistry(boolean defaultRegistry) { this.defaultRegistry = defaultRegistry; }
    public String getTokenHash() { return tokenHash; }
    public void setTokenHash(String tokenHash) { this.tokenHash = tokenHash; }
    public boolean isActive() { return active; }
    public void setActive(boolean active) { this.active = active; }
    public boolean isClosed() { return closed; }
    public void setClosed(boolean closed) { this.closed = closed; }
    public String getEventName() { return eventName; }
    public void setEventName(String eventName) { this.eventName = eventName; }
    public LocalDate getEventDate() { return eventDate; }
    public void setEventDate(LocalDate eventDate) { this.eventDate = eventDate; }
    public String getEventNote() { return eventNote; }
    public void setEventNote(String eventNote) { this.eventNote = eventNote; }
    public Instant getEventReminderQueuedAt() { return eventReminderQueuedAt; }
    public void setEventReminderQueuedAt(Instant eventReminderQueuedAt) {
        this.eventReminderQueuedAt = eventReminderQueuedAt;
    }
    public boolean isEventReminderEnabled() { return eventReminderEnabled; }
    public void setEventReminderEnabled(boolean eventReminderEnabled) {
        this.eventReminderEnabled = eventReminderEnabled;
    }
    public int getEventReminderDaysBefore() { return eventReminderDaysBefore; }
    public void setEventReminderDaysBefore(int eventReminderDaysBefore) {
        this.eventReminderDaysBefore = eventReminderDaysBefore;
    }
    public long getEventReminderGeneration() { return eventReminderGeneration; }
    public void invalidateEventReminder() {
        eventReminderGeneration = Math.incrementExact(eventReminderGeneration);
        eventReminderQueuedAt = null;
    }
    public Instant getCreatedAt() { return createdAt; }
}
