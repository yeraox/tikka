-- A sale lasts 2 hours at most and there is never more than one. The hours already set are shortened to fit.
UPDATE event SET sale_closes_at = LEAST(sale_closes_at, sale_opens_at + interval '2 hours');

UPDATE event e SET sale_closes_at = GREATEST(following.opens - interval '30 minutes', e.sale_opens_at + interval '1 minute')
FROM (SELECT id, lead(sale_opens_at) OVER (ORDER BY sale_opens_at, id) AS opens FROM event WHERE status = 'APPROVED') following
WHERE following.id = e.id AND e.sale_closes_at > following.opens - interval '30 minutes';

-- The last word if two changes ever got past the application, which also asks for 30 minutes in between.
ALTER TABLE event ADD CONSTRAINT event_one_sale_at_a_time
    EXCLUDE USING gist (tstzrange(sale_opens_at, sale_closes_at) WITH &&) WHERE (status = 'APPROVED');
