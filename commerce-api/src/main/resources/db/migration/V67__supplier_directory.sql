CREATE TABLE suppliers (
    id BIGINT NOT NULL AUTO_INCREMENT,
    name VARCHAR(200) NOT NULL,
    contact_name VARCHAR(200),
    email VARCHAR(254),
    phone VARCHAR(50),
    active BOOLEAN NOT NULL DEFAULT TRUE,
    revision BIGINT NOT NULL DEFAULT 0,
    PRIMARY KEY (id)
);

CREATE INDEX idx_suppliers_active_name ON suppliers (active, name, id);
ALTER TABLE purchase_orders ADD COLUMN supplier_id BIGINT;
ALTER TABLE purchase_orders ADD CONSTRAINT fk_purchase_order_supplier FOREIGN KEY (supplier_id) REFERENCES suppliers (id);
CREATE INDEX idx_purchase_orders_supplier_id ON purchase_orders (supplier_id);
