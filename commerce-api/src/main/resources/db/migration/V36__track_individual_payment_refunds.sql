CREATE TABLE payment_refunds (
    id BIGINT NOT NULL AUTO_INCREMENT,
    payment_id BIGINT NOT NULL,
    return_id BIGINT,
    amount DECIMAL(12, 2) NOT NULL,
    status VARCHAR(16) NOT NULL,
    provider_reference VARCHAR(128),
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    CONSTRAINT uq_payment_refunds_return UNIQUE (return_id),
    CONSTRAINT uq_payment_refunds_provider_reference UNIQUE (provider_reference),
    CONSTRAINT fk_payment_refunds_payment
        FOREIGN KEY (payment_id) REFERENCES payments (id)
        ON DELETE CASCADE,
    CONSTRAINT fk_payment_refunds_return
        FOREIGN KEY (return_id) REFERENCES order_returns (id)
        ON DELETE CASCADE
);

INSERT INTO payment_refunds (
    payment_id, return_id, amount, status, provider_reference, created_at
)
SELECT p.id,
       r.id,
       COALESCE(r.refund_amount, p.amount),
       CASE
           WHEN p.status = 'REFUND_PENDING' THEN 'PENDING'
           WHEN p.status = 'REFUND_FAILED' THEN 'FAILED'
           ELSE 'SUCCEEDED'
       END,
       p.refund_reference,
       p.created_at
FROM payments p
LEFT JOIN order_returns r ON r.order_id = p.order_id
WHERE p.refund_reference IS NOT NULL
  AND p.status IN ('REFUND_PENDING', 'PARTIALLY_REFUNDED', 'REFUNDED', 'REFUND_FAILED');
