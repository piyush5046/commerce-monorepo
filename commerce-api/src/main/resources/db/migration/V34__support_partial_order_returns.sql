ALTER TABLE order_returns
    ADD COLUMN refund_amount DECIMAL(12, 2) NULL;

UPDATE order_returns
SET refund_amount = (
    SELECT total_amount FROM orders WHERE orders.id = order_returns.order_id
)
WHERE refund_amount IS NULL;

ALTER TABLE order_returns
    MODIFY COLUMN refund_amount DECIMAL(12, 2) NOT NULL;

CREATE TABLE order_return_items (
    id BIGINT NOT NULL AUTO_INCREMENT,
    return_id BIGINT NOT NULL,
    order_item_id BIGINT NOT NULL,
    quantity INT NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uq_order_return_items_line UNIQUE (return_id, order_item_id),
    CONSTRAINT fk_order_return_items_return
        FOREIGN KEY (return_id) REFERENCES order_returns (id)
        ON DELETE CASCADE,
    CONSTRAINT fk_order_return_items_order_item
        FOREIGN KEY (order_item_id) REFERENCES order_items (id)
        ON DELETE CASCADE
);

INSERT INTO order_return_items (return_id, order_item_id, quantity)
SELECT r.id, oi.id, oi.quantity
FROM order_returns r
JOIN order_items oi ON oi.order_id = r.order_id;
