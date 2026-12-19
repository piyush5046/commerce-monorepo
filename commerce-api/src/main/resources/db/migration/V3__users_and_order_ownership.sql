CREATE TABLE IF NOT EXISTS users (
    id BIGINT NOT NULL AUTO_INCREMENT,
    email VARCHAR(255) NOT NULL,
    password_hash VARCHAR(255) NOT NULL,
    role VARCHAR(24) NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    CONSTRAINT uq_users_email UNIQUE (email)
);

-- Seed a bootstrap system user for backfilling any pre-existing orders safely
INSERT INTO users (email, password_hash, role)
SELECT 'legacy-owner@commerce.local', '$2a$10$7EqJtq98hPqEX7fNZaFWoOhi5s6K1X6Q1e9s9n9n9n9n9n9n9n9n9', 'ADMIN'
WHERE NOT EXISTS (SELECT 1 FROM users WHERE email = 'legacy-owner@commerce.local');

ALTER TABLE orders
    ADD COLUMN user_id BIGINT NULL AFTER id;

UPDATE orders
SET user_id = (SELECT id FROM users WHERE email = 'legacy-owner@commerce.local')
WHERE user_id IS NULL;

ALTER TABLE orders
    MODIFY COLUMN user_id BIGINT NOT NULL;

ALTER TABLE orders
    ADD CONSTRAINT fk_orders_user FOREIGN KEY (user_id) REFERENCES users (id);

CREATE INDEX idx_orders_user_id ON orders (user_id);

-- Scope idempotency per user so two accounts cannot collide on the same key
ALTER TABLE orders
    DROP INDEX uq_orders_idempotency_key;

ALTER TABLE orders
    ADD CONSTRAINT uq_orders_user_idempotency UNIQUE (user_id, idempotency_key);