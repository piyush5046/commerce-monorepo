ALTER TABLE products ADD COLUMN replenishment_target INT NULL;

CREATE INDEX idx_purchase_order_lines_product ON purchase_order_lines (product_id, purchase_order_id);
