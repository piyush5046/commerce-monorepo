ALTER TABLE products ADD COLUMN reorder_point INT NULL;
ALTER TABLE products ADD COLUMN low_stock_alert_generation BIGINT NOT NULL DEFAULT 0;
ALTER TABLE products ADD CONSTRAINT chk_product_reorder_point CHECK (reorder_point IS NULL OR reorder_point >= 0);
