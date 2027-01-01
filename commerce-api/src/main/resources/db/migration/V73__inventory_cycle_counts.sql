CREATE TABLE inventory_cycle_counts (
    id BIGINT NOT NULL AUTO_INCREMENT,
    created_by VARCHAR(255) NOT NULL,
    request_key VARCHAR(36) NOT NULL,
    created_at TIMESTAMP(6) NOT NULL,
    closed_by VARCHAR(255),
    closed_at TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT uq_cycle_count_request UNIQUE (created_by, request_key)
);

CREATE TABLE inventory_cycle_count_lines (
    id BIGINT NOT NULL AUTO_INCREMENT,
    cycle_count_id BIGINT NOT NULL,
    product_id BIGINT NOT NULL,
    sku VARCHAR(64) NOT NULL,
    product_name VARCHAR(255) NOT NULL,
    variant_size VARCHAR(64),
    variant_color VARCHAR(64),
    revision BIGINT NOT NULL DEFAULT 0,
    baseline_stock INT,
    baseline_movement_id BIGINT,
    started_at TIMESTAMP(6),
    started_by VARCHAR(255),
    counted_stock INT,
    counted_at TIMESTAMP(6),
    counted_by VARCHAR(255),
    applied_at TIMESTAMP(6),
    applied_by VARCHAR(255),
    adjustment_reason VARCHAR(500),
    PRIMARY KEY (id),
    CONSTRAINT fk_cycle_count_line_count FOREIGN KEY (cycle_count_id) REFERENCES inventory_cycle_counts (id),
    CONSTRAINT uq_cycle_count_line_product UNIQUE (cycle_count_id, product_id)
);

ALTER TABLE inventory_movements ADD COLUMN cycle_count_id BIGINT;
CREATE INDEX idx_cycle_count_movement ON inventory_movements (cycle_count_id);
ALTER TABLE inventory_movements ADD CONSTRAINT fk_inventory_movement_cycle_count
    FOREIGN KEY (cycle_count_id) REFERENCES inventory_cycle_counts (id);
CREATE INDEX idx_cycle_count_lines_count ON inventory_cycle_count_lines (cycle_count_id, id);
