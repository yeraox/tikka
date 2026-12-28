-- A sale lasts a few hours and then closes. If places are left, the organizer opens it again: these two columns
-- are the current window. The rules (12 hours at most, closed 1 hour before the event) are the application's.
ALTER TABLE event ADD COLUMN sale_closes_at TIMESTAMPTZ;

UPDATE event SET sale_closes_at = LEAST(sale_opens_at + interval '12 hours', starts_at - interval '1 hour');
UPDATE event SET sale_closes_at = sale_opens_at + interval '1 minute' WHERE sale_closes_at <= sale_opens_at;

ALTER TABLE event ALTER COLUMN sale_closes_at SET NOT NULL;
ALTER TABLE event ADD CONSTRAINT event_sale_window CHECK (sale_closes_at > sale_opens_at);

-- Two more kinds of venue: a festival ground and a round arena.
ALTER TABLE venue DROP CONSTRAINT venue_type_check;
ALTER TABLE venue ADD CONSTRAINT venue_type_check
    CHECK (type IN ('STADIUM', 'ARENA', 'THEATRE', 'CLUB', 'FESTIVAL', 'ROUND_ARENA'));
