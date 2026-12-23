ALTER TABLE order_returns
    ADD COLUMN exchange_product_id BIGINT NULL;

ALTER TABLE order_returns
    ADD COLUMN exchange_carrier VARCHAR(80) NULL;

ALTER TABLE order_returns
    ADD COLUMN exchange_tracking_number VARCHAR(120) NULL;

ALTER TABLE order_returns
    ADD COLUMN exchanged_at TIMESTAMP NULL;

ALTER TABLE order_returns
    ADD CONSTRAINT fk_order_returns_exchange_product
        FOREIGN KEY (exchange_product_id) REFERENCES products (id);
