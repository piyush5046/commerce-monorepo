CREATE TABLE shipping_addresses (
    id BIGINT NOT NULL AUTO_INCREMENT,
    user_id BIGINT NOT NULL,
    label VARCHAR(50) NOT NULL,
    recipient_name VARCHAR(120) NOT NULL,
    phone VARCHAR(40) NOT NULL,
    address_line1 VARCHAR(255) NOT NULL,
    address_line2 VARCHAR(255),
    city VARCHAR(120) NOT NULL,
    region VARCHAR(120) NOT NULL,
    postal_code VARCHAR(32) NOT NULL,
    country VARCHAR(120) NOT NULL,
    default_address BOOLEAN NOT NULL DEFAULT FALSE,
    PRIMARY KEY (id),
    CONSTRAINT fk_shipping_addresses_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,
    INDEX idx_shipping_addresses_user_id (user_id)
);

ALTER TABLE orders
    ADD COLUMN shipping_label VARCHAR(50);

ALTER TABLE orders
    ADD COLUMN shipping_recipient_name VARCHAR(120);

ALTER TABLE orders
    ADD COLUMN shipping_phone VARCHAR(40);

ALTER TABLE orders
    ADD COLUMN shipping_address_line1 VARCHAR(255);

ALTER TABLE orders
    ADD COLUMN shipping_address_line2 VARCHAR(255);

ALTER TABLE orders
    ADD COLUMN shipping_city VARCHAR(120);

ALTER TABLE orders
    ADD COLUMN shipping_region VARCHAR(120);

ALTER TABLE orders
    ADD COLUMN shipping_postal_code VARCHAR(32);

ALTER TABLE orders
    ADD COLUMN shipping_country VARCHAR(120);
