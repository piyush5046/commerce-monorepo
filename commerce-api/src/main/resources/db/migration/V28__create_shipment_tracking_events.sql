CREATE TABLE shipment_tracking_events (
    id BIGINT NOT NULL AUTO_INCREMENT,
    order_id BIGINT NOT NULL,
    event_key VARCHAR(64) NOT NULL,
    event_id VARCHAR(128) NULL,
    status VARCHAR(32) NOT NULL,
    occurred_at TIMESTAMP(6) NOT NULL,
    location VARCHAR(120) NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    CONSTRAINT uq_shipment_tracking_event_key UNIQUE (order_id, event_key),
    CONSTRAINT fk_shipment_tracking_events_order
        FOREIGN KEY (order_id) REFERENCES orders (id) ON DELETE CASCADE
);

CREATE INDEX idx_shipment_tracking_events_timeline
    ON shipment_tracking_events (order_id, occurred_at, id);
