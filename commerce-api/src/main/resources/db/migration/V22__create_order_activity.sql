CREATE TABLE order_activity (
    id BIGINT NOT NULL AUTO_INCREMENT,
    order_id BIGINT NOT NULL,
    category VARCHAR(16) NOT NULL,
    status VARCHAR(32) NOT NULL,
    actor VARCHAR(255) NULL,
    created_at TIMESTAMP(6) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT fk_order_activity_order FOREIGN KEY (order_id) REFERENCES orders(id),
    INDEX idx_order_activity_order_id (order_id, id)
);
