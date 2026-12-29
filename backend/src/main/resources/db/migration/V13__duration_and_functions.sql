-- How long an event lasts. Its venue is taken from two hours before to two hours after (SaleCalendar).
ALTER TABLE event ADD COLUMN duration_minutes INT NOT NULL DEFAULT 120 CHECK (duration_minutes BETWEEN 15 AND 1440);

-- An event may have several functions (dates). Each one is a row with its own seats and availability, and all but the
-- first point to the main one. Everything else (name, sale, status, prices) is the same in all of them.
ALTER TABLE event ADD COLUMN main_id BIGINT REFERENCES event (id) CHECK (main_id <> id);
ALTER TABLE event ADD COLUMN series_id BIGINT NOT NULL GENERATED ALWAYS AS (COALESCE(main_id, id)) STORED;
CREATE INDEX event_series_idx ON event (series_id);

-- One sale at a time still, but the functions of an event share theirs.
CREATE EXTENSION IF NOT EXISTS btree_gist;
ALTER TABLE event DROP CONSTRAINT event_one_sale_at_a_time;
ALTER TABLE event ADD CONSTRAINT event_one_sale_at_a_time
    EXCLUDE USING gist (series_id WITH <>, tstzrange(sale_opens_at, sale_closes_at) WITH &&) WHERE (status = 'APPROVED');

-- One purchase per account and event, whatever the function. The series is copied to the order because an index cannot
-- look it up in another table; a trigger does it, so that it is never wrong.
ALTER TABLE orders ADD COLUMN series_id BIGINT REFERENCES event (id);
UPDATE orders o SET series_id = e.series_id FROM event e WHERE e.id = o.event_id;
ALTER TABLE orders ALTER COLUMN series_id SET NOT NULL;
CREATE FUNCTION set_order_series() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    SELECT series_id INTO NEW.series_id FROM event WHERE id = NEW.event_id;
    RETURN NEW;
END $$;
CREATE TRIGGER order_series BEFORE INSERT OR UPDATE OF event_id ON orders FOR EACH ROW EXECUTE FUNCTION set_order_series();
DROP INDEX orders_one_purchase_per_event_idx;
CREATE UNIQUE INDEX orders_one_purchase_per_event_idx ON orders (account_id, series_id) WHERE status IN ('PENDING', 'PAID');
CREATE INDEX orders_card_series_idx ON orders (card_fingerprint, series_id);
