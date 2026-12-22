ALTER TABLE notification_outbox
    ADD COLUMN retry_generation INT NOT NULL DEFAULT 0;

CREATE INDEX idx_notification_outbox_admin_created
    ON notification_outbox (created_at, id);

CREATE INDEX idx_notification_outbox_admin_status_created
    ON notification_outbox (status, created_at, id);
