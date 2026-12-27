-- What kind of show an event is; the frontend picks the event cover from it.
ALTER TABLE event ADD COLUMN category VARCHAR(16) NOT NULL DEFAULT 'OTHER'
    CHECK (category IN ('MUSIC', 'THEATRE', 'DANCE', 'SPORT', 'OTHER'));
