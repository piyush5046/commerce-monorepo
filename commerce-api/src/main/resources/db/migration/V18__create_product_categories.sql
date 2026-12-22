CREATE TABLE categories (
    id BIGINT NOT NULL AUTO_INCREMENT,
    name VARCHAR(100) NOT NULL,
    name_key VARCHAR(200) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uq_categories_name_key UNIQUE (name_key)
);

ALTER TABLE products ADD COLUMN category_id BIGINT NULL;
ALTER TABLE products ADD CONSTRAINT fk_products_category FOREIGN KEY (category_id) REFERENCES categories(id);
CREATE INDEX idx_products_category ON products(category_id);
