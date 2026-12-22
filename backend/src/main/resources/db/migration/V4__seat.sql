CREATE TABLE seat (
    id                BIGSERIAL PRIMARY KEY,
    zone_id           BIGINT           NOT NULL REFERENCES zone (id),
    row_label         VARCHAR(8)       NOT NULL,
    number            INT              NOT NULL CHECK (number > 0),
    x                 DOUBLE PRECISION NOT NULL,
    y                 DOUBLE PRECISION NOT NULL,
    accessible        BOOLEAN          NOT NULL DEFAULT FALSE,
    companion_seat_id BIGINT UNIQUE REFERENCES seat (id),
    UNIQUE (zone_id, row_label, number),
    CHECK (companion_seat_id IS NULL OR accessible),
    CHECK (companion_seat_id IS NULL OR companion_seat_id <> id)
);

CREATE INDEX seat_zone_id_idx ON seat (zone_id);
