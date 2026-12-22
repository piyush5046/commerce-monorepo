ALTER TABLE products ADD COLUMN parent_product_id BIGINT NULL;
ALTER TABLE products ADD COLUMN variant_size VARCHAR(64) NULL;
ALTER TABLE products ADD COLUMN variant_color VARCHAR(64) NULL;
ALTER TABLE products ADD COLUMN variant_key VARCHAR(260) NULL;
ALTER TABLE products ADD CONSTRAINT fk_variant_parent FOREIGN KEY (parent_product_id) REFERENCES products(id) ON DELETE CASCADE;
ALTER TABLE products ADD CONSTRAINT uq_variant_options UNIQUE (parent_product_id, variant_key);
ALTER TABLE order_items ADD COLUMN variant_size_snapshot VARCHAR(64) NULL;
ALTER TABLE order_items ADD COLUMN variant_color_snapshot VARCHAR(64) NULL;
