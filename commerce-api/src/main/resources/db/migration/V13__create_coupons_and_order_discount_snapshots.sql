CREATE TABLE coupons (
    id BIGINT NOT NULL AUTO_INCREMENT,
    code VARCHAR(32) NOT NULL,
    type VARCHAR(20) NOT NULL,
    discount_value DECIMAL(12, 2) NOT NULL,
    expires_at TIMESTAMP NULL,
    max_redemptions INT NULL,
    redemption_count INT NOT NULL DEFAULT 0,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    CONSTRAINT uq_coupons_code UNIQUE (code),
    CONSTRAINT chk_coupons_redemption_count CHECK (redemption_count >= 0),
    CONSTRAINT chk_coupons_max_redemptions CHECK (max_redemptions IS NULL OR max_redemptions > 0),
    CONSTRAINT chk_coupons_value CHECK (discount_value > 0)
);

ALTER TABLE orders
    ADD COLUMN subtotal_amount DECIMAL(12, 2) NOT NULL DEFAULT 0;

ALTER TABLE orders
    ADD COLUMN discount_amount DECIMAL(12, 2) NOT NULL DEFAULT 0;

ALTER TABLE orders
    ADD COLUMN coupon_code_snapshot VARCHAR(32) NULL;

UPDATE orders SET subtotal_amount = total_amount;
