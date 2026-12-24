ALTER TABLE wishlist_gift_reservations
    ADD COLUMN expires_at TIMESTAMP NULL;

UPDATE wishlist_gift_reservations
    SET expires_at = TIMESTAMPADD(HOUR, 24, created_at);

ALTER TABLE wishlist_gift_reservations
    MODIFY COLUMN expires_at TIMESTAMP NOT NULL;

CREATE INDEX idx_wishlist_gift_reservation_expiration
    ON wishlist_gift_reservations (active, order_id, purchased, expires_at);

CREATE TABLE gift_registry_settings (
    id BIGINT NOT NULL,
    reservation_hold_hours INT NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT chk_gift_registry_reservation_hold_hours
        CHECK (reservation_hold_hours BETWEEN 1 AND 720)
);

INSERT INTO gift_registry_settings (id, reservation_hold_hours)
VALUES (1, 24);
