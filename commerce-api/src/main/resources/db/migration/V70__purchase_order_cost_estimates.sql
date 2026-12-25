ALTER TABLE purchase_orders ADD COLUMN cost_currency VARCHAR(3);
ALTER TABLE purchase_order_lines ADD COLUMN unit_cost DECIMAL(12, 2);
ALTER TABLE replenishment_drafts ADD COLUMN cost_currency VARCHAR(3);
ALTER TABLE replenishment_draft_lines ADD COLUMN unit_cost DECIMAL(12, 2);
