ALTER TABLE order_returns DROP FOREIGN KEY fk_order_returns_order;
ALTER TABLE order_returns DROP INDEX uq_order_returns_order;
ALTER TABLE order_returns
    ADD CONSTRAINT fk_order_returns_order
    FOREIGN KEY (order_id) REFERENCES orders (id)
    ON DELETE CASCADE;
