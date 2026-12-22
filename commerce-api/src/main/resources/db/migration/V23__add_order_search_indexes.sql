CREATE INDEX idx_orders_user_created_id ON orders (user_id, created_at, id);
CREATE INDEX idx_payments_order_created_id ON payments (order_id, created_at, id);
