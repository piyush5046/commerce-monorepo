package com.example.commerce.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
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

@Entity
@Table(
    name = "wishlist_registry_collaborators",
    uniqueConstraints = @UniqueConstraint(
        name = "uq_wishlist_registry_collaborator",
        columnNames = {"registry_id", "user_id"}
    )
)
public class WishlistRegistryCollaborator {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "registry_id", nullable = false)
    private WishlistShareLink registry;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private WishlistRegistryCollaboratorStatus status = WishlistRegistryCollaboratorStatus.PENDING;

    @Column(name = "invited_at", nullable = false, updatable = false)
    private Instant invitedAt;

    @Column(name = "accepted_at")
    private Instant acceptedAt;

    @PrePersist
    void onCreate() {
        if (invitedAt == null) invitedAt = Instant.now();
    }

    public Long getId() { return id; }
    public WishlistShareLink getRegistry() { return registry; }
    public void setRegistry(WishlistShareLink registry) { this.registry = registry; }
    public User getUser() { return user; }
    public void setUser(User user) { this.user = user; }
    public WishlistRegistryCollaboratorStatus getStatus() { return status; }
    public void accept(Instant acceptedAt) {
        this.status = WishlistRegistryCollaboratorStatus.ACCEPTED;
        this.acceptedAt = acceptedAt;
    }
    public Instant getInvitedAt() { return invitedAt; }
    public Instant getAcceptedAt() { return acceptedAt; }
}
