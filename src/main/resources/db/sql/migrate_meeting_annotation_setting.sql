-- Only the room preference is persistent. Annotation content is temporary Redis state.
-- Local MVP Hibernate ddl-auto=update adds this column automatically.
ALTER TABLE meeting_room_settings
  ADD COLUMN participant_annotation_enabled BOOLEAN NOT NULL DEFAULT FALSE;
