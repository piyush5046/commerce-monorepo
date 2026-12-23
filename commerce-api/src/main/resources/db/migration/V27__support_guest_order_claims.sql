ALTER TABLE users ADD COLUMN email_verified BOOLEAN NOT NULL DEFAULT FALSE;

CREATE TABLE guest_order_claim_tokens (
    id BIGINT NOT NULL AUTO_INCREMENT,
    user_id BIGINT NOT NULL,
    order_id BIGINT NOT NULL,
    token_hash VARCHAR(64) NOT NULL,
    expires_at TIMESTAMP NOT NULL,
    used_at TIMESTAMP NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    CONSTRAINT uq_guest_order_claim_tokens_hash UNIQUE (token_hash),
    CONSTRAINT fk_guest_order_claim_tokens_user FOREIGN KEY (user_id) REFERENCES users (id),
    CONSTRAINT fk_guest_order_claim_tokens_order FOREIGN KEY (order_id) REFERENCES orders (id)
);

CREATE INDEX idx_guest_order_claim_tokens_user_created
    ON guest_order_claim_tokens (user_id, created_at);
CREATE INDEX idx_guest_order_claim_tokens_order
    ON guest_order_claim_tokens (order_id);
