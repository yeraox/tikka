-- Data of the load test (docs/fases/fase-9.md): 1,000 buyers and two events with the sale open.
-- Safe to run again: it does nothing if the data is already there.
CREATE EXTENSION IF NOT EXISTS pgcrypto;

INSERT INTO account (email, password_hash, role)
SELECT 'load-organizer@tikka.test', 'unused', 'ORGANIZER'
ON CONFLICT (email) DO NOTHING;

-- password of every buyer: load-password (one bcrypt hash for all, computed once)
INSERT INTO account (email, password_hash, role)
SELECT 'load' || g || '@tikka.test', h.hash, 'BUYER'
FROM (SELECT '{bcrypt}' || crypt('load-password', gen_salt('bf', 10)) AS hash) h,
     generate_series(1, 1000) g
ON CONFLICT (email) DO NOTHING;

DO $$
DECLARE
    v BIGINT; stalls BIGINT; floor_zone BIGINT; organizer BIGINT; a BIGINT; b BIGINT;
BEGIN
    IF EXISTS (SELECT 1 FROM event WHERE name = 'Carga A') THEN
        RETURN;
    END IF;
    SELECT id INTO organizer FROM account WHERE email = 'load-organizer@tikka.test';
    INSERT INTO venue (name) VALUES ('Recinto de carga') RETURNING id INTO v;
    INSERT INTO zone (venue_id, name, type) VALUES (v, 'Gradas', 'SEATED') RETURNING id INTO stalls;
    INSERT INTO zone (venue_id, name, type) VALUES (v, 'Pista', 'GENERAL') RETURNING id INTO floor_zone;
    -- 20 rows of 25 seats: 500
    INSERT INTO seat (zone_id, row_label, number, x, y)
    SELECT stalls, chr(64 + r), n, n * 12.0, 10 + r * 14.0
    FROM generate_series(1, 20) r, generate_series(1, 25) n;
    INSERT INTO event (venue_id, organizer_id, name, starts_at, sale_opens_at, sale_closes_at, status, purchase_limit)
    VALUES (v, organizer, 'Carga A', now() + interval '30 days', now() - interval '1 day', now() + interval '1 day', 'APPROVED', 4)
    RETURNING id INTO a;
    INSERT INTO event (venue_id, organizer_id, name, starts_at, sale_opens_at, sale_closes_at, status, purchase_limit)
    VALUES (v, organizer, 'Carga B', now() + interval '31 days', now() - interval '1 day', now() + interval '1 day', 'APPROVED', 4)
    RETURNING id INTO b;
    INSERT INTO event_zone (event_id, zone_id, price, capacity) VALUES (a, stalls, 55.00, NULL);
    INSERT INTO event_zone (event_id, zone_id, price, capacity) VALUES (b, floor_zone, 38.00, 200);
END $$;
