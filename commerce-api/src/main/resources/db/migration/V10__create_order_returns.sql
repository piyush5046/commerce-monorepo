CREATE TABLE order_returns (
    id BIGINT NOT NULL AUTO_INCREMENT,
    order_id BIGINT NOT NULL,
    status VARCHAR(32) NOT NULL,
    reason VARCHAR(1000) NOT NULL,
    admin_note VARCHAR(1000),
    requested_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    reviewed_at TIMESTAMP NULL,
    received_at TIMESTAMP NULL,
    completed_at TIMESTAMP NULL,
    PRIMARY KEY (id),
    CONSTRAINT uq_order_returns_order UNIQUE (order_id),
    CONSTRAINT fk_order_returns_order
        FOREIGN KEY (order_id) REFERENCES orders (id)
        ON DELETE CASCADE
);
