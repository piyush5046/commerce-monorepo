ALTER TABLE wishlist_share_links
    ADD COLUMN event_reminder_enabled BOOLEAN NOT NULL DEFAULT TRUE;

ALTER TABLE wishlist_share_links
    ADD COLUMN event_reminder_days_before INT NOT NULL DEFAULT 7;

ALTER TABLE wishlist_share_links
    ADD COLUMN event_reminder_generation BIGINT NOT NULL DEFAULT 0;

ALTER TABLE wishlist_share_links
    ADD CONSTRAINT chk_wishlist_share_reminder_days
        CHECK (event_reminder_days_before IN (1, 7, 14));
