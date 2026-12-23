ALTER TABLE users
    ADD COLUMN out_for_delivery_email_enabled BOOLEAN NOT NULL DEFAULT TRUE;

ALTER TABLE users
    ADD COLUMN delivery_exception_email_enabled BOOLEAN NOT NULL DEFAULT TRUE;
