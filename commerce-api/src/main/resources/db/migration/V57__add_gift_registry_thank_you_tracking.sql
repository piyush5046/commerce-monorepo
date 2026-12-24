ALTER TABLE wishlist_gift_reservations
    ADD COLUMN thanked BOOLEAN NOT NULL DEFAULT FALSE;

ALTER TABLE wishlist_gift_reservations
    ADD COLUMN thank_you_note VARCHAR(500);
