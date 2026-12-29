-- An approved event can be cancelled: its purchases are given back.
ALTER TABLE event DROP CONSTRAINT event_status_check;
ALTER TABLE event ADD CONSTRAINT event_status_check CHECK (status IN ('DRAFT', 'IN_REVIEW', 'REJECTED', 'APPROVED', 'CANCELLED'));
ALTER TABLE event ADD COLUMN cancellation_reason VARCHAR(500);

-- Whether its sale was ever opened again: from then on no changes can be asked for.
ALTER TABLE event ADD COLUMN reopened BOOLEAN NOT NULL DEFAULT FALSE;

-- The illustration chosen by the organizer; without one, that of its category.
ALTER TABLE event ADD COLUMN cover VARCHAR(30);

-- What an organizer asks to change in an approved event, and why. What was approved stands until it is accepted.
CREATE TABLE change_request (
    id         BIGSERIAL PRIMARY KEY,
    event_id   BIGINT       NOT NULL REFERENCES event (id),
    reason     VARCHAR(500) NOT NULL,
    name       VARCHAR(150) NOT NULL,
    starts     TEXT         NOT NULL,
    prices     TEXT         NOT NULL,
    status     VARCHAR(10)  NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING', 'ACCEPTED', 'REJECTED', 'WITHDRAWN')),
    answer     VARCHAR(500),
    created_at TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX change_request_one_pending_idx ON change_request (event_id) WHERE status = 'PENDING';

-- What has happened to each event, by whom and why.
CREATE TABLE event_history (
    id         BIGSERIAL PRIMARY KEY,
    event_id   BIGINT      NOT NULL REFERENCES event (id) ON DELETE CASCADE,
    account_id BIGINT      NOT NULL REFERENCES account (id),
    action     VARCHAR(20) NOT NULL,
    reason     VARCHAR(500),
    at         TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX event_history_event_idx ON event_history (event_id, id);

ALTER TABLE account ADD COLUMN display_name VARCHAR(60);
ALTER TABLE account ADD COLUMN last_seen_at TIMESTAMPTZ;
