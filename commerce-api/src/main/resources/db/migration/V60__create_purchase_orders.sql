CREATE TABLE purchase_orders (
    id BIGINT NOT NULL AUTO_INCREMENT,
    supplier VARCHAR(200) NOT NULL,
    status VARCHAR(32) NOT NULL,
    created_by VARCHAR(255) NOT NULL,
    created_at TIMESTAMP(6) NOT NULL,
    cancelled_by VARCHAR(255) NULL,
    cancelled_at TIMESTAMP(6) NULL,
    PRIMARY KEY (id)
);

CREATE TABLE purchase_order_lines (
    id BIGINT NOT NULL AUTO_INCREMENT,
    purchase_order_id BIGINT NOT NULL,
    product_id BIGINT NOT NULL,
    sku VARCHAR(64) NOT NULL,
    product_name VARCHAR(255) NOT NULL,
    variant_size VARCHAR(64) NULL,
    variant_color VARCHAR(64) NULL,
    ordered_quantity INT NOT NULL,
    received_quantity INT NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    CONSTRAINT fk_po_line_order FOREIGN KEY (purchase_order_id) REFERENCES purchase_orders (id),
    CONSTRAINT uq_po_line_product UNIQUE (purchase_order_id, product_id)
);

CREATE TABLE purchase_order_receipts (
    id BIGINT NOT NULL AUTO_INCREMENT,
    purchase_order_id BIGINT NOT NULL,
    line_id BIGINT NOT NULL,
    request_key VARCHAR(36) NOT NULL,
    expected_received INT NOT NULL,
    quantity INT NOT NULL,
    received_by VARCHAR(255) NOT NULL,
    received_at TIMESTAMP(6) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT fk_po_receipt_order FOREIGN KEY (purchase_order_id) REFERENCES purchase_orders (id),
    CONSTRAINT fk_po_receipt_line FOREIGN KEY (line_id) REFERENCES purchase_order_lines (id),
    CONSTRAINT uq_po_receipt_key UNIQUE (purchase_order_id, request_key)
);

CREATE INDEX idx_po_receipts_order ON purchase_order_receipts (purchase_order_id, id);

ALTER TABLE inventory_movements ADD COLUMN purchase_order_id BIGINT NULL;
