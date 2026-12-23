ALTER TABLE order_returns
    ADD COLUMN return_carrier VARCHAR(80) NULL;

ALTER TABLE order_returns
    ADD COLUMN return_tracking_number VARCHAR(120) NULL;
