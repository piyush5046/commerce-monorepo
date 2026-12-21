ALTER TABLE payments
    ADD COLUMN payment_intent_reference VARCHAR(128);

ALTER TABLE payments
    ADD CONSTRAINT uq_payments_payment_intent_reference UNIQUE (payment_intent_reference);

ALTER TABLE payments
    ADD COLUMN refund_reference VARCHAR(128);
