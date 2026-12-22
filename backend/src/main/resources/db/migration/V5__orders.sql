CREATE TABLE orders (
    id               UUID PRIMARY KEY,
    account_id       BIGINT         NOT NULL REFERENCES account (id),
    reservation_id   UUID           NOT NULL,
    event_id         BIGINT         NOT NULL REFERENCES event (id),
    zone_id          BIGINT         NOT NULL REFERENCES zone (id),
    quantity         INT            NOT NULL CHECK (quantity > 0),
    amount           NUMERIC(10, 2) NOT NULL CHECK (amount >= 0),
    status           VARCHAR(10)    NOT NULL CHECK (status IN ('PENDING', 'PAID', 'FAILED', 'EXPIRED', 'REFUNDED')),
    attempt          INT            NOT NULL CHECK (attempt > 0),
    card_last4       CHAR(4)        NOT NULL,
    card_fingerprint VARCHAR(64)    NOT NULL,
    created_at       TIMESTAMPTZ    NOT NULL DEFAULT now(),
    updated_at       TIMESTAMPTZ    NOT NULL DEFAULT now()
);

CREATE INDEX orders_account_event_idx ON orders (account_id, event_id);
CREATE INDEX orders_card_event_idx ON orders (card_fingerprint, event_id);
CREATE INDEX orders_pending_idx ON orders (created_at) WHERE status = 'PENDING';

-- One row per seat of a numbered-zone order. A seat can be in only one active order per event:
-- active while the order is PENDING or PAID, inactive once it is FAILED, EXPIRED or REFUNDED.
-- This is where PostgreSQL has the last word over Redis.
CREATE TABLE order_seat (
    order_id UUID    NOT NULL REFERENCES orders (id),
    event_id BIGINT  NOT NULL REFERENCES event (id),
    seat_id  BIGINT  NOT NULL REFERENCES seat (id),
    active   BOOLEAN NOT NULL DEFAULT TRUE,
    PRIMARY KEY (order_id, seat_id)
);

CREATE UNIQUE INDEX order_seat_one_active_per_event_idx ON order_seat (event_id, seat_id) WHERE active;

CREATE TABLE ticket (
    id         BIGSERIAL PRIMARY KEY,
    code       VARCHAR(20) NOT NULL UNIQUE,
    order_id   UUID        NOT NULL REFERENCES orders (id),
    seat_id    BIGINT REFERENCES seat (id),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX ticket_order_idx ON ticket (order_id);

-- Webhook deliveries already processed, so a repeated one has no effect.
CREATE TABLE webhook_event (
    event_id    VARCHAR(100) PRIMARY KEY,
    order_id    UUID,
    received_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
