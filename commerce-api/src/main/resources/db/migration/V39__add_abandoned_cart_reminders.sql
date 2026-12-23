ALTER TABLE users
    ADD COLUMN abandoned_cart_email_enabled BOOLEAN NOT NULL DEFAULT FALSE;

ALTER TABLE users
    ADD COLUMN cart_updated_at TIMESTAMP NULL;

ALTER TABLE users
    ADD COLUMN cart_version BIGINT NOT NULL DEFAULT 0;

ALTER TABLE users
    ADD COLUMN last_cart_reminder_version BIGINT NOT NULL DEFAULT 0;
