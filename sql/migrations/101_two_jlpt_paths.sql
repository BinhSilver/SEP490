-- [JLAS-W0108] Allow two independent JLPT paths without sharing the unique study day.
-- Re-runnable; apply through the normal database release process before deploying the matching Java code.
SET @jpath_entry_check = (SELECT COUNT(*) FROM information_schema.table_constraints
    WHERE constraint_schema = DATABASE() AND table_name = 'jpath_user_path'
    AND constraint_name = 'chk_jpath_path_entry_source' AND constraint_type = 'CHECK');
SET @jpath_sql = IF(@jpath_entry_check > 0,
    'ALTER TABLE jpath_user_path DROP CHECK chk_jpath_path_entry_source', 'SELECT 1');
PREPARE jpath_stmt FROM @jpath_sql; EXECUTE jpath_stmt; DEALLOCATE PREPARE jpath_stmt;
ALTER TABLE jpath_user_path ADD CONSTRAINT chk_jpath_path_entry_source
    CHECK (entry_source IN ('SMART_TEST','FROM_ZERO','ABANDONED_TEST','ADD_PATH'));

SET @jpath_new_active = (SELECT COUNT(*) FROM information_schema.statistics
    WHERE table_schema = DATABASE() AND table_name = 'jpath_user_path' AND index_name = 'uk_jpath_path_active_pair');
SET @jpath_sql = IF(@jpath_new_active = 0,
    'ALTER TABLE jpath_user_path ADD UNIQUE KEY uk_jpath_path_active_pair (user_id, open_level, target_level, active_flag)',
    'SELECT 1');
PREPARE jpath_stmt FROM @jpath_sql; EXECUTE jpath_stmt; DEALLOCATE PREPARE jpath_stmt;

SET @jpath_old_active = (SELECT COUNT(*) FROM information_schema.statistics
    WHERE table_schema = DATABASE() AND table_name = 'jpath_user_path' AND index_name = 'uk_jpath_path_active');
SET @jpath_sql = IF(@jpath_old_active > 0,
    'ALTER TABLE jpath_user_path DROP INDEX uk_jpath_path_active', 'SELECT 1');
PREPARE jpath_stmt FROM @jpath_sql; EXECUTE jpath_stmt; DEALLOCATE PREPARE jpath_stmt;

SET @jpath_new_day = (SELECT COUNT(*) FROM information_schema.statistics
    WHERE table_schema = DATABASE() AND table_name = 'jpath_daily_plan' AND index_name = 'uk_jpath_plan_path_day');
SET @jpath_sql = IF(@jpath_new_day = 0,
    'ALTER TABLE jpath_daily_plan ADD UNIQUE KEY uk_jpath_plan_path_day (path_id, study_day)', 'SELECT 1');
PREPARE jpath_stmt FROM @jpath_sql; EXECUTE jpath_stmt; DEALLOCATE PREPARE jpath_stmt;

SET @jpath_old_day = (SELECT COUNT(*) FROM information_schema.statistics
    WHERE table_schema = DATABASE() AND table_name = 'jpath_daily_plan' AND index_name = 'uk_jpath_plan_user_day');
SET @jpath_sql = IF(@jpath_old_day > 0,
    'ALTER TABLE jpath_daily_plan DROP INDEX uk_jpath_plan_user_day', 'SELECT 1');
PREPARE jpath_stmt FROM @jpath_sql; EXECUTE jpath_stmt; DEALLOCATE PREPARE jpath_stmt;
