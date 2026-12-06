-- Session-scoped whiteboards. Apply once on manually managed schemas.
-- Hibernate ddl-auto=update creates the same columns/table locally.
-- Keep meeting_whiteboard_objects and old room metadata as legacy data: they
-- contain no session reference and cannot reconstruct historical lesson boards.
-- Never copy a shared room board into every historical session.
ALTER TABLE meeting_sessions
    ADD COLUMN whiteboard_epoch BIGINT NOT NULL DEFAULT 0,
    ADD COLUMN whiteboard_version BIGINT NOT NULL DEFAULT 0,
    ADD COLUMN whiteboard_page_count INT NOT NULL DEFAULT 1,
    ADD COLUMN whiteboard_active_page INT NOT NULL DEFAULT 1;

CREATE TABLE meeting_session_whiteboard_objects (
    id VARCHAR(36) NOT NULL PRIMARY KEY,
    runtime_session_id VARCHAR(36) NOT NULL,
    object_id VARCHAR(36) NOT NULL,
    page_number INT NOT NULL DEFAULT 1,
    payload TEXT NOT NULL,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    CONSTRAINT uk_whiteboard_session_object UNIQUE (runtime_session_id, object_id),
    INDEX idx_whiteboard_session_page (runtime_session_id, page_number)
);
