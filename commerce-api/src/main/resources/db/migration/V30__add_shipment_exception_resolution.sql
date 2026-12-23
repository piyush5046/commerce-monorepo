ALTER TABLE shipment_tracking_events
    ADD COLUMN resolved_at TIMESTAMP(6) NULL;

ALTER TABLE shipment_tracking_events
    ADD COLUMN resolution_note VARCHAR(1000) NULL;

ALTER TABLE shipment_tracking_events
    ADD COLUMN resolved_by VARCHAR(255) NULL;

CREATE INDEX idx_shipment_exception_queue
    ON shipment_tracking_events (status, resolved_at, occurred_at, id);
