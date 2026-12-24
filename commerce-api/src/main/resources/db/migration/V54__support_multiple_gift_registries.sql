CREATE INDEX idx_wishlist_share_user ON wishlist_share_links (user_id);

ALTER TABLE wishlist_share_links DROP INDEX uq_wishlist_share_user;

ALTER TABLE wishlist_share_links
    ADD COLUMN registry_name VARCHAR(80) NOT NULL DEFAULT 'My Registry';

ALTER TABLE wishlist_share_links
    ADD COLUMN default_registry BOOLEAN NOT NULL DEFAULT FALSE;

UPDATE wishlist_share_links
SET default_registry = TRUE;

INSERT INTO wishlist_share_links (user_id, token_hash, active, registry_name, default_registry)
SELECT owners.user_id,
       LPAD(CAST(owners.user_id AS CHAR), 64, '0'),
       FALSE,
       'My Registry',
       TRUE
FROM (SELECT DISTINCT user_id FROM wishlist_items) owners
LEFT JOIN wishlist_share_links registries ON registries.user_id = owners.user_id
WHERE registries.id IS NULL;

ALTER TABLE wishlist_items
    ADD COLUMN registry_id BIGINT NULL;

UPDATE wishlist_items items
SET registry_id = (
    SELECT registries.id
    FROM wishlist_share_links registries
    WHERE registries.user_id = items.user_id
      AND registries.default_registry = TRUE
);

ALTER TABLE wishlist_items
    MODIFY COLUMN registry_id BIGINT NOT NULL;

ALTER TABLE wishlist_items
    DROP INDEX uq_wishlist_user_product;

ALTER TABLE wishlist_items
    ADD CONSTRAINT uq_wishlist_registry_product UNIQUE (registry_id, product_id);

ALTER TABLE wishlist_items
    ADD CONSTRAINT fk_wishlist_registry FOREIGN KEY (registry_id) REFERENCES wishlist_share_links (id);

CREATE INDEX idx_wishlist_registry_created
    ON wishlist_items (registry_id, created_at, id);
