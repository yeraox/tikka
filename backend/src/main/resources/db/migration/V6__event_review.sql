-- Why an administrator rejected an event; cleared when the organizer sends it to review again.
ALTER TABLE event ADD COLUMN rejection_reason VARCHAR(500);
