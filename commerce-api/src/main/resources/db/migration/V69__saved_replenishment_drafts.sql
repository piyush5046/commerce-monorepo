CREATE TABLE replenishment_drafts (
    id BIGINT NOT NULL AUTO_INCREMENT,
    owner_id BIGINT NOT NULL,
    supplier_id BIGINT NOT NULL,
    revision BIGINT NOT NULL DEFAULT 0,
    purchase_order_id BIGINT,
    created_at TIMESTAMP(6) NOT NULL,
    updated_at TIMESTAMP(6) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT fk_replenishment_draft_owner FOREIGN KEY (owner_id) REFERENCES users (id),
    CONSTRAINT fk_replenishment_draft_supplier FOREIGN KEY (supplier_id) REFERENCES suppliers (id),
    CONSTRAINT fk_replenishment_draft_order FOREIGN KEY (purchase_order_id) REFERENCES purchase_orders (id),
    CONSTRAINT uq_replenishment_draft_order UNIQUE (purchase_order_id)
);

CREATE INDEX idx_replenishment_drafts_owner ON replenishment_drafts (owner_id, id);

CREATE TABLE replenishment_draft_lines (
    id BIGINT NOT NULL AUTO_INCREMENT,
    draft_id BIGINT NOT NULL,
    product_id BIGINT NOT NULL,
    sku VARCHAR(64) NOT NULL,
    product_name VARCHAR(255) NOT NULL,
    variant_size VARCHAR(64),
    variant_color VARCHAR(64),
    quantity INT,
    PRIMARY KEY (id),
    CONSTRAINT fk_replenishment_line_draft FOREIGN KEY (draft_id) REFERENCES replenishment_drafts (id),
    CONSTRAINT uq_replenishment_line_product UNIQUE (draft_id, product_id)
);
