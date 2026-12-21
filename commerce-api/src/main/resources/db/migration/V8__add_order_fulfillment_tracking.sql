ALTER TABLE orders
    ADD COLUMN carrier VARCHAR(80);

ALTER TABLE orders
    ADD COLUMN tracking_number VARCHAR(120);

ALTER TABLE orders
    ADD COLUMN shipped_at TIMESTAMP NULL;

ALTER TABLE orders
    ADD COLUMN delivered_at TIMESTAMP NULL;
