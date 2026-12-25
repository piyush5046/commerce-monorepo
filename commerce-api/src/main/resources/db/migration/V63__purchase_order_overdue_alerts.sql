ALTER TABLE purchase_orders ADD COLUMN arrival_date_generation BIGINT NOT NULL DEFAULT 0;

CREATE INDEX idx_purchase_orders_overdue ON purchase_orders (status, expected_arrival_date, id);
