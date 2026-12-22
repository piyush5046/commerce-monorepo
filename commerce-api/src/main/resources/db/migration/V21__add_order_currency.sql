ALTER TABLE orders ADD COLUMN currency VARCHAR(3) NULL;
ALTER TABLE orders ADD COLUMN currency_reconciled_by VARCHAR(255) NULL;
ALTER TABLE orders ADD COLUMN currency_reconciled_at TIMESTAMP(6) NULL;
ALTER TABLE orders ADD COLUMN currency_reconciliation_note VARCHAR(500) NULL;
