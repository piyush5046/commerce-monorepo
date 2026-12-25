CREATE TABLE purchase_order_follow_ups (
    id BIGINT NOT NULL AUTO_INCREMENT,
    purchase_order_id BIGINT NOT NULL,
    note_text VARCHAR(2000) NOT NULL,
    recorded_by VARCHAR(255) NOT NULL,
    recorded_at TIMESTAMP(6) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT fk_po_follow_up_order FOREIGN KEY (purchase_order_id) REFERENCES purchase_orders (id)
);

CREATE INDEX idx_po_follow_ups_order ON purchase_order_follow_ups (purchase_order_id, id);
