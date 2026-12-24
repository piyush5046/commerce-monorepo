ALTER TABLE wishlist_items
    ADD COLUMN gift_priority VARCHAR(16) NOT NULL DEFAULT 'NORMAL';

ALTER TABLE wishlist_items
    ADD CONSTRAINT chk_wishlist_item_gift_priority
        CHECK (gift_priority IN ('LOW', 'NORMAL', 'HIGH'));
