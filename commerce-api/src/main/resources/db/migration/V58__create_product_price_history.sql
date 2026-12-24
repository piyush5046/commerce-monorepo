CREATE TABLE product_price_history (
    id BIGINT NOT NULL AUTO_INCREMENT,
    product_id BIGINT NOT NULL,
    price DECIMAL(12,2) NOT NULL,
    recorded_at TIMESTAMP(6) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT fk_product_price_history_product
        FOREIGN KEY (product_id) REFERENCES products(id) ON DELETE CASCADE,
    INDEX idx_product_price_history_product_recorded (product_id, recorded_at, id)
);

INSERT INTO product_price_history (product_id, price, recorded_at)
SELECT id, price, CURRENT_TIMESTAMP(6)
FROM products;
