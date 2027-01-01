CREATE TABLE purchase_order_invoices (
    id BIGINT NOT NULL AUTO_INCREMENT,
    purchase_order_id BIGINT NOT NULL,
    request_key VARCHAR(36) NOT NULL,
    invoice_number VARCHAR(100) NOT NULL,
    active_number_key VARCHAR(100) NULL,
    invoice_date DATE NOT NULL,
    currency VARCHAR(3) NOT NULL,
    recorded_by VARCHAR(255) NOT NULL,
    recorded_at TIMESTAMP(6) NOT NULL,
    voided_by VARCHAR(255) NULL,
    voided_at TIMESTAMP(6) NULL,
    void_reason VARCHAR(500) NULL,
    PRIMARY KEY (id),
    CONSTRAINT fk_po_invoice_order FOREIGN KEY (purchase_order_id) REFERENCES purchase_orders (id),
    CONSTRAINT uq_po_invoice_request UNIQUE (purchase_order_id, request_key),
    CONSTRAINT uq_po_invoice_number UNIQUE (purchase_order_id, active_number_key)
);

CREATE TABLE purchase_order_invoice_lines (
    id BIGINT NOT NULL AUTO_INCREMENT,
    invoice_id BIGINT NOT NULL,
    purchase_order_line_id BIGINT NOT NULL,
    quantity INT NOT NULL,
    unit_cost DECIMAL(12, 2) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT fk_po_invoice_line_invoice FOREIGN KEY (invoice_id) REFERENCES purchase_order_invoices (id),
    CONSTRAINT fk_po_invoice_line_order_line FOREIGN KEY (purchase_order_line_id) REFERENCES purchase_order_lines (id),
    CONSTRAINT uq_po_invoice_line UNIQUE (invoice_id, purchase_order_line_id)
);

CREATE INDEX idx_po_invoices_order ON purchase_order_invoices (purchase_order_id, id);
CREATE INDEX idx_po_invoice_lines_order_line ON purchase_order_invoice_lines (purchase_order_line_id);
