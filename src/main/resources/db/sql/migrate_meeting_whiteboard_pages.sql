-- Apply once AFTER migrate_meeting_whiteboard.sql for manually managed schemas.
-- Existing content becomes page 1. Local ddl-auto=update uses the JPA defaults.
ALTER TABLE meeting_room_settings
    ADD COLUMN whiteboard_page_count INT NOT NULL DEFAULT 1,
    ADD COLUMN whiteboard_active_page INT NOT NULL DEFAULT 1;

ALTER TABLE meeting_whiteboard_objects
    ADD COLUMN page_number INT NOT NULL DEFAULT 1,
    ADD INDEX idx_whiteboard_room_page (room_id, page_number);
