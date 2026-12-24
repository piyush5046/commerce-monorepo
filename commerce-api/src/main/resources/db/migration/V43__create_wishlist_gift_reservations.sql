CREATE TABLE wishlist_gift_reservations (
    id BIGINT NOT NULL AUTO_INCREMENT,
    share_link_id BIGINT NOT NULL,
    wishlist_item_id BIGINT NOT NULL,
    token_hash VARCHAR(64) NOT NULL,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    CONSTRAINT uq_wishlist_gift_reservation_item UNIQUE (share_link_id, wishlist_item_id),
    CONSTRAINT uq_wishlist_gift_reservation_token UNIQUE (token_hash),
    CONSTRAINT fk_wishlist_gift_reservation_share FOREIGN KEY (share_link_id)
        REFERENCES wishlist_share_links (id) ON DELETE CASCADE,
    CONSTRAINT fk_wishlist_gift_reservation_item FOREIGN KEY (wishlist_item_id)
        REFERENCES wishlist_items (id) ON DELETE CASCADE
);
