ALTER TABLE purchase_orders ADD COLUMN next_follow_up_date DATE;
CREATE INDEX idx_po_follow_up_due ON purchase_orders (status, next_follow_up_date, id);
