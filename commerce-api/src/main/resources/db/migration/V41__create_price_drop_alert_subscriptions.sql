CREATE TABLE price_drop_alert_subscriptions (
    id BIGINT NOT NULL AUTO_INCREMENT,
    user_id BIGINT NOT NULL,
    product_id BIGINT NOT NULL,
    reference_price DECIMAL(12, 2) NOT NULL,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    notification_generation INT NOT NULL DEFAULT 1,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    CONSTRAINT uq_price_drop_alert_user_product UNIQUE (user_id, product_id),
    CONSTRAINT chk_price_drop_alert_generation CHECK (notification_generation > 0),
    CONSTRAINT fk_price_drop_alert_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,
    CONSTRAINT fk_price_drop_alert_product FOREIGN KEY (product_id) REFERENCES products (id) ON DELETE CASCADE
);

CREATE INDEX idx_price_drop_alert_product_active
    ON price_drop_alert_subscriptions (product_id, active, id);
