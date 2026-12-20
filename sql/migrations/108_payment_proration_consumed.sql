-- Đánh dấu đơn Plus đã được trừ tiền khi nâng cấp sang Pro để không bao giờ bị trừ hai lần.
-- Chạy lại được nhiều lần (MySQL 8.0+).
SET NAMES utf8mb4;

-- 1. Cột payments.prorated_by_payment_id
SET @j108_col = (SELECT COUNT(*) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'payments' AND COLUMN_NAME = 'prorated_by_payment_id');
SET @j108_sql = IF(@j108_col = 0,
    'ALTER TABLE payments ADD COLUMN prorated_by_payment_id BIGINT UNSIGNED NULL AFTER proration_extra_days', 'DO 0');
PREPARE j108_stmt FROM @j108_sql; EXECUTE j108_stmt; DEALLOCATE PREPARE j108_stmt;

-- 2. Index (user_id, prorated_by_payment_id)
SET @j108_idx = (SELECT COUNT(*) FROM information_schema.STATISTICS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'payments' AND INDEX_NAME = 'idx_payments_user_prorated');
SET @j108_sql = IF(@j108_idx = 0,
    'CREATE INDEX idx_payments_user_prorated ON payments (user_id, prorated_by_payment_id)', 'DO 0');
PREPARE j108_stmt FROM @j108_sql; EXECUTE j108_stmt; DEALLOCATE PREPARE j108_stmt;

-- 3. Foreign key tới payments(id) ON DELETE SET NULL
SET @j108_fk = (SELECT COUNT(*) FROM information_schema.TABLE_CONSTRAINTS
    WHERE CONSTRAINT_SCHEMA = DATABASE() AND TABLE_NAME = 'payments'
      AND CONSTRAINT_NAME = 'fk_payment_prorated_by' AND CONSTRAINT_TYPE = 'FOREIGN KEY');
SET @j108_sql = IF(@j108_fk = 0,
    'ALTER TABLE payments ADD CONSTRAINT fk_payment_prorated_by FOREIGN KEY (prorated_by_payment_id) REFERENCES payments(id) ON DELETE SET NULL',
    'DO 0');
PREPARE j108_stmt FROM @j108_sql; EXECUTE j108_stmt; DEALLOCATE PREPARE j108_stmt;
