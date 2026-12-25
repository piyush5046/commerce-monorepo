ALTER TABLE products ADD COLUMN preferred_supplier_id BIGINT;
ALTER TABLE products ADD CONSTRAINT fk_product_preferred_supplier
    FOREIGN KEY (preferred_supplier_id) REFERENCES suppliers (id);
CREATE INDEX idx_products_preferred_supplier_id ON products (preferred_supplier_id);
