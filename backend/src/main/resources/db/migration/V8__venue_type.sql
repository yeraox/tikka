-- The kind of venue; the frontend draws its plan from it.
ALTER TABLE venue ADD COLUMN type VARCHAR(16) NOT NULL DEFAULT 'THEATRE'
    CHECK (type IN ('STADIUM', 'ARENA', 'THEATRE', 'CLUB'));
