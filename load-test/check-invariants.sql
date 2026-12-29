-- Invariants of the sale, to run against the database when a load test ends (docs/fases/fase-9).
-- Every query must return NO rows. It reads the database directly on purpose: after a load test
-- the question is "what did PostgreSQL really record?", not "what did the API say?".

-- 1. A seat sold, or in a pending order, twice in the same event.
SELECT event_id, seat_id, count(*) AS orders
FROM order_seat
WHERE active
GROUP BY event_id, seat_id
HAVING count(*) > 1;

-- 2. Two tickets for the same seat of the same event.
SELECT o.event_id, t.seat_id, count(*) AS tickets
FROM ticket t
JOIN orders o ON o.id = t.order_id
WHERE t.seat_id IS NOT NULL AND o.status = 'PAID'
GROUP BY o.event_id, t.seat_id
HAVING count(*) > 1;

-- 3. A general zone with more places sold or pending than its capacity.
SELECT o.event_id, o.zone_id, sum(o.quantity) AS places, ez.capacity
FROM orders o
JOIN event_zone ez ON ez.event_id = o.event_id AND ez.zone_id = o.zone_id
WHERE ez.capacity IS NOT NULL AND o.status IN ('PENDING', 'PAID')
GROUP BY o.event_id, o.zone_id, ez.capacity
HAVING sum(o.quantity) > ez.capacity;

-- 4. A paid order whose number of tickets is not its number of places.
SELECT o.id, o.quantity, count(t.id) AS tickets
FROM orders o
LEFT JOIN ticket t ON t.order_id = o.id
WHERE o.status = 'PAID'
GROUP BY o.id, o.quantity
HAVING count(t.id) <> o.quantity;

-- 5. Tickets of an order that was not paid.
SELECT t.id, t.order_id, o.status
FROM ticket t
JOIN orders o ON o.id = t.order_id
WHERE o.status <> 'PAID';

-- 6. More places bought by an account, or with a card, than the limit of the event.
SELECT o.account_id, o.series_id, sum(o.quantity) AS places, e.purchase_limit
FROM orders o
JOIN event e ON e.id = o.series_id
WHERE o.status IN ('PENDING', 'PAID')
GROUP BY o.account_id, o.series_id, e.purchase_limit
HAVING sum(o.quantity) > e.purchase_limit;

SELECT o.card_fingerprint, o.series_id, sum(o.quantity) AS places, e.purchase_limit
FROM orders o
JOIN event e ON e.id = o.series_id
WHERE o.status IN ('PENDING', 'PAID')
GROUP BY o.card_fingerprint, o.series_id, e.purchase_limit
HAVING sum(o.quantity) > e.purchase_limit;

-- 7. An account with more than one purchase, paid or pending, in the same event, all its functions together.
SELECT account_id, series_id, count(*) AS orders
FROM orders
WHERE status IN ('PENDING', 'PAID')
GROUP BY account_id, series_id
HAVING count(*) > 1;
