ALTER TABLE purchase_order_receipts ADD COLUMN reversed_by VARCHAR(255);
ALTER TABLE purchase_order_receipts ADD COLUMN reversed_at TIMESTAMP(6);
ALTER TABLE purchase_order_receipts ADD COLUMN reversal_reason VARCHAR(500);

ALTER TABLE inventory_movements ADD COLUMN purchase_order_receipt_id BIGINT;
ALTER TABLE inventory_movements ADD CONSTRAINT fk_movement_purchase_receipt
    FOREIGN KEY (purchase_order_receipt_id) REFERENCES purchase_order_receipts (id);
CREATE INDEX idx_movement_purchase_receipt ON inventory_movements (purchase_order_receipt_id);
