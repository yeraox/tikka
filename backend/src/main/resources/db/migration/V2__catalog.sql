CREATE TABLE venue (
    id   BIGSERIAL PRIMARY KEY,
    name VARCHAR(100) NOT NULL
);

CREATE TABLE zone (
    id       BIGSERIAL PRIMARY KEY,
    venue_id BIGINT      NOT NULL REFERENCES venue (id),
    name     VARCHAR(60) NOT NULL,
    type     VARCHAR(10) NOT NULL CHECK (type IN ('SEATED', 'GENERAL'))
);

CREATE TABLE event (
    id             BIGSERIAL PRIMARY KEY,
    venue_id       BIGINT       NOT NULL REFERENCES venue (id),
    organizer_id   BIGINT       NOT NULL REFERENCES account (id),
    name           VARCHAR(150) NOT NULL,
    starts_at      TIMESTAMPTZ  NOT NULL,
    sale_opens_at  TIMESTAMPTZ  NOT NULL,
    status         VARCHAR(20)  NOT NULL CHECK (status IN ('DRAFT', 'IN_REVIEW', 'REJECTED', 'APPROVED')),
    purchase_limit INT          NOT NULL DEFAULT 4 CHECK (purchase_limit > 0)
);

CREATE TABLE event_zone (
    id       BIGSERIAL PRIMARY KEY,
    event_id BIGINT         NOT NULL REFERENCES event (id),
    zone_id  BIGINT         NOT NULL REFERENCES zone (id),
    price    NUMERIC(10, 2) NOT NULL CHECK (price >= 0),
    capacity INT CHECK (capacity > 0),
    UNIQUE (event_id, zone_id)
);
