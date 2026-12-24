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
    name = "wishlist_items",
    uniqueConstraints = @UniqueConstraint(
        name = "uq_wishlist_registry_product",
        columnNames = {"registry_id", "product_id"}
    )
)
public class WishlistItem {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "registry_id", nullable = false)
    private WishlistShareLink registry;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "product_id", nullable = false)
    private Product product;

    @Column(name = "desired_gift_quantity", nullable = false)
    private int desiredGiftQuantity = 1;

    @Enumerated(EnumType.STRING)
    @Column(name = "gift_priority", nullable = false, length = 16)
    private WishlistPriority priority = WishlistPriority.NORMAL;

    @Column(name = "gift_note", length = 500)
    private String giftNote;

    @Column(name = "gift_category", length = 80)
    private String giftCategory;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @PrePersist
    void onCreate() {
        if (createdAt == null) createdAt = Instant.now();
    }

    public Long getId() { return id; }
    public User getUser() { return user; }
    public void setUser(User user) { this.user = user; }
    public WishlistShareLink getRegistry() { return registry; }
    public void setRegistry(WishlistShareLink registry) { this.registry = registry; }
    public Product getProduct() { return product; }
    public void setProduct(Product product) { this.product = product; }
    public int getDesiredGiftQuantity() { return desiredGiftQuantity; }
    public void setDesiredGiftQuantity(int desiredGiftQuantity) {
        this.desiredGiftQuantity = desiredGiftQuantity;
    }
    public WishlistPriority getPriority() { return priority; }
    public void setPriority(WishlistPriority priority) { this.priority = priority; }
    public String getGiftNote() { return giftNote; }
    public void setGiftNote(String giftNote) { this.giftNote = giftNote; }
    public String getGiftCategory() { return giftCategory; }
    public void setGiftCategory(String giftCategory) { this.giftCategory = giftCategory; }
    public Instant getCreatedAt() { return createdAt; }
}
