-- Seats of a row with the same block have no aisle between them. Until now the aisle existed only in the drawing.
ALTER TABLE seat ADD COLUMN block INT NOT NULL DEFAULT 1 CHECK (block > 0);

-- Existing rows keep the aisle where the map drew it, in the middle; one seat further in the zones where that would
-- part an accessible seat from its companion.
WITH middle AS (
    SELECT zone_id, row_label, ceil(count(*) / 2.0) AS last FROM seat GROUP BY zone_id, row_label
), parted AS (
    SELECT DISTINCT a.zone_id
    FROM seat a
    JOIN seat c ON c.id = a.companion_seat_id
    JOIN middle m ON m.zone_id = a.zone_id AND m.row_label = a.row_label
    WHERE least(a.number, c.number) <= m.last AND greatest(a.number, c.number) > m.last
)
UPDATE seat s SET block = 2
FROM middle m
WHERE m.zone_id = s.zone_id AND m.row_label = s.row_label
  AND s.number > m.last + CASE WHEN s.zone_id IN (SELECT zone_id FROM parted) THEN 1 ELSE 0 END;
