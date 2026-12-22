-- What the sale ended up with (informative; the checks are in check-invariants.sql).
SELECT e.name AS event, z.name AS zone, o.status, count(*) AS orders, sum(o.quantity) AS places
FROM orders o JOIN event e ON e.id = o.event_id JOIN zone z ON z.id = o.zone_id
GROUP BY e.name, z.name, o.status ORDER BY e.name, o.status;
