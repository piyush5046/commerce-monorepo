ALTER TABLE wishlist_gift_reservations ADD COLUMN order_id BIGINT;
ALTER TABLE wishlist_gift_reservations
    ADD CONSTRAINT fk_wishlist_gift_reservation_order FOREIGN KEY (order_id) REFERENCES orders (id);
ALTER TABLE wishlist_gift_reservations
    ADD COLUMN purchased BOOLEAN NOT NULL DEFAULT FALSE;

CREATE INDEX idx_wishlist_gift_reservation_order
    ON wishlist_gift_reservations (order_id, active, purchased);
