-- MySQL 8+, run after init_ai_realtime_schema.sql, before the new application starts.
-- Existing sessions retain the default worker; this migration is repeatable.
SET @ai_worker_column_sql = IF(
  EXISTS(SELECT 1 FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'ai_realtime_sessions'
      AND column_name = 'worker_id'),
  'SELECT 1',
  'ALTER TABLE ai_realtime_sessions ADD COLUMN worker_id VARCHAR(64) NULL'
);
PREPARE ai_worker_column_stmt FROM @ai_worker_column_sql;
EXECUTE ai_worker_column_stmt;
DEALLOCATE PREPARE ai_worker_column_stmt;
