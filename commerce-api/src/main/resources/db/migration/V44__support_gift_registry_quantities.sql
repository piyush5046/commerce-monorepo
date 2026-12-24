ALTER TABLE wishlist_items ADD COLUMN desired_gift_quantity INT NOT NULL DEFAULT 1;
ALTER TABLE wishlist_items
    ADD CONSTRAINT chk_wishlist_desired_gift_quantity CHECK (desired_gift_quantity > 0);

CREATE INDEX idx_wishlist_gift_reservation_share_link ON wishlist_gift_reservations (share_link_id);
ALTER TABLE wishlist_gift_reservations DROP INDEX uq_wishlist_gift_reservation_item;
ALTER TABLE wishlist_gift_reservations ADD COLUMN quantity INT NOT NULL DEFAULT 1;
ALTER TABLE wishlist_gift_reservations
    ADD CONSTRAINT chk_wishlist_gift_reservation_quantity CHECK (quantity > 0);

CREATE INDEX idx_wishlist_gift_reservation_item_active
    ON wishlist_gift_reservations (wishlist_item_id, active);
