-- One purchase per account and event: PostgreSQL has the last word. Failed, expired and refunded orders do not count.
CREATE UNIQUE INDEX orders_one_purchase_per_event_idx ON orders (account_id, event_id)
    WHERE status IN ('PENDING', 'PAID');
