-- Apply once for manually managed schemas; local ddl-auto=update uses the JPA mappings.
ALTER TABLE meeting_room_settings
    ADD COLUMN participant_whiteboard_enabled BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN whiteboard_epoch BIGINT NOT NULL DEFAULT 0,
    ADD COLUMN whiteboard_version BIGINT NOT NULL DEFAULT 0;

ALTER TABLE meeting_sessions
    ADD COLUMN presentation_source VARCHAR(20) NOT NULL DEFAULT 'NONE',
    ADD COLUMN presentation_version BIGINT NOT NULL DEFAULT 0,
    ADD COLUMN screen_share_sid VARCHAR(100) NULL;

CREATE TABLE meeting_whiteboard_objects (
    id VARCHAR(36) NOT NULL PRIMARY KEY,
    room_id VARCHAR(36) NOT NULL,
    object_id VARCHAR(36) NOT NULL,
    payload TEXT NOT NULL,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    CONSTRAINT uk_whiteboard_room_object UNIQUE (room_id, object_id)
);
