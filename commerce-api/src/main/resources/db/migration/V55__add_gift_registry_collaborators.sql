CREATE TABLE wishlist_registry_collaborators (
    id BIGINT NOT NULL AUTO_INCREMENT,
    registry_id BIGINT NOT NULL,
    user_id BIGINT NOT NULL,
    status VARCHAR(16) NOT NULL DEFAULT 'PENDING',
    invited_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    accepted_at TIMESTAMP NULL,
    PRIMARY KEY (id),
    CONSTRAINT uq_wishlist_registry_collaborator UNIQUE (registry_id, user_id),
    CONSTRAINT fk_wishlist_collaborator_registry
        FOREIGN KEY (registry_id) REFERENCES wishlist_share_links (id),
    CONSTRAINT fk_wishlist_collaborator_user
        FOREIGN KEY (user_id) REFERENCES users (id)
);

CREATE INDEX idx_wishlist_collaborator_user_status
    ON wishlist_registry_collaborators (user_id, status, invited_at);
