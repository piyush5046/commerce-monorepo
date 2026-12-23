ALTER TABLE orders MODIFY COLUMN user_id BIGINT NULL;

ALTER TABLE orders ADD COLUMN guest_email VARCHAR(255) NULL;
ALTER TABLE orders ADD COLUMN guest_access_token_hash VARCHAR(64) NULL;
ALTER TABLE orders ADD COLUMN guest_idempotency_key VARCHAR(128) NULL;

ALTER TABLE orders ADD CONSTRAINT uq_orders_guest_idempotency UNIQUE (guest_idempotency_key);
ALTER TABLE orders ADD CONSTRAINT uq_orders_guest_access_token UNIQUE (guest_access_token_hash);
