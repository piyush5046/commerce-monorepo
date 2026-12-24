CREATE TABLE wishlist_registry_activity (
    id BIGINT NOT NULL AUTO_INCREMENT,
    registry_id BIGINT NOT NULL,
    actor_name VARCHAR(255) NOT NULL,
    action VARCHAR(48) NOT NULL,
    summary VARCHAR(300) NOT NULL,
    occurred_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    CONSTRAINT fk_wishlist_registry_activity_registry
        FOREIGN KEY (registry_id) REFERENCES wishlist_share_links (id)
);

CREATE INDEX idx_wishlist_registry_activity_recent
    ON wishlist_registry_activity (registry_id, occurred_at, id);
