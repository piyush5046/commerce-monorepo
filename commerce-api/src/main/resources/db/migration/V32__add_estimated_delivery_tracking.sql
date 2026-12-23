ALTER TABLE orders
    ADD COLUMN estimated_delivery_at TIMESTAMP(6) NULL;

ALTER TABLE users
    ADD COLUMN estimated_delivery_email_enabled BOOLEAN NOT NULL DEFAULT TRUE;
