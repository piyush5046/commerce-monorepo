CREATE TABLE wishlist_share_links (
    id BIGINT NOT NULL AUTO_INCREMENT,
    user_id BIGINT NOT NULL,
    token_hash VARCHAR(64) NOT NULL,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    CONSTRAINT uq_wishlist_share_user UNIQUE (user_id),
    CONSTRAINT uq_wishlist_share_token_hash UNIQUE (token_hash),
    CONSTRAINT fk_wishlist_share_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE
);
