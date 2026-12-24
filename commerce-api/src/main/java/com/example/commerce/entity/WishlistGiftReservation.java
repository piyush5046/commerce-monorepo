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

@Entity
@Table(
    name = "wishlist_gift_reservations",
    uniqueConstraints = @UniqueConstraint(
        name = "uq_wishlist_gift_reservation_token",
        columnNames = "token_hash"
    )
)
public class WishlistGiftReservation {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "share_link_id", nullable = false)
    private WishlistShareLink shareLink;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "wishlist_item_id", nullable = false)
    private WishlistItem wishlistItem;

    @Column(name = "token_hash", nullable = false, length = 64)
    private String tokenHash;

    @Column(nullable = false)
    private int quantity = 1;

    @Column(nullable = false)
    private boolean active = true;

    @Column(name = "order_id")
    private Long orderId;

    @Column(nullable = false)
    private boolean purchased;

    @Column(name = "thanked", nullable = false)
    private boolean thanked;

    @Column(name = "thank_you_note", length = 500)
    private String thankYouNote;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @PrePersist
    void onCreate() {
        if (createdAt == null) createdAt = Instant.now();
    }

    public Long getId() { return id; }
    public WishlistShareLink getShareLink() { return shareLink; }
    public void setShareLink(WishlistShareLink shareLink) { this.shareLink = shareLink; }
    public WishlistItem getWishlistItem() { return wishlistItem; }
    public void setWishlistItem(WishlistItem wishlistItem) { this.wishlistItem = wishlistItem; }
    public String getTokenHash() { return tokenHash; }
    public void setTokenHash(String tokenHash) { this.tokenHash = tokenHash; }
    public int getQuantity() { return quantity; }
    public void setQuantity(int quantity) { this.quantity = quantity; }
    public boolean isActive() { return active; }
    public void setActive(boolean active) { this.active = active; }
    public Long getOrderId() { return orderId; }
    public void setOrderId(Long orderId) { this.orderId = orderId; }
    public boolean isPurchased() { return purchased; }
    public void setPurchased(boolean purchased) { this.purchased = purchased; }
    public boolean isThanked() { return thanked; }
    public void setThanked(boolean thanked) { this.thanked = thanked; }
    public String getThankYouNote() { return thankYouNote; }
    public void setThankYouNote(String thankYouNote) { this.thankYouNote = thankYouNote; }
    public Instant getExpiresAt() { return expiresAt; }
    public void setExpiresAt(Instant expiresAt) { this.expiresAt = expiresAt; }
    public boolean isExpiredUnorderedAt(Instant now) {
        return orderId == null && !purchased
            && expiresAt != null && !expiresAt.isAfter(now);
    }
    public Instant getCreatedAt() { return createdAt; }
}
