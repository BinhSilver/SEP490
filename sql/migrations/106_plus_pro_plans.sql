-- Gói Free / Plus / Pro theo cost.md: thêm tier cho premium_plans, cột quy đổi nâng gói cho payments
-- và CHECK plan_kind cho ai_allowance. Chạy lại được nhiều lần (MySQL 8.0.16+).
SET NAMES utf8mb4;
SET @j106_old_safe_updates = @@SQL_SAFE_UPDATES;
SET SQL_SAFE_UPDATES = 0;

-- 1. premium_plans.tier
SET @j106_exists = (SELECT COUNT(*) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'premium_plans' AND COLUMN_NAME = 'tier');
SET @j106_sql = IF(@j106_exists = 0,
    'ALTER TABLE premium_plans ADD COLUMN tier VARCHAR(10) NOT NULL DEFAULT ''PRO'' AFTER is_active', 'DO 0');
PREPARE j106_stmt FROM @j106_sql; EXECUTE j106_stmt; DEALLOCATE PREPARE j106_stmt;

SET @j106_exists = (SELECT COUNT(*) FROM information_schema.TABLE_CONSTRAINTS
    WHERE CONSTRAINT_SCHEMA = DATABASE() AND TABLE_NAME = 'premium_plans' AND CONSTRAINT_NAME = 'chk_premium_plan_tier');
SET @j106_sql = IF(@j106_exists = 0,
    'ALTER TABLE premium_plans ADD CONSTRAINT chk_premium_plan_tier CHECK (tier IN (''FREE'',''PLUS'',''PRO''))', 'DO 0');
PREPARE j106_stmt FROM @j106_sql; EXECUTE j106_stmt; DEALLOCATE PREPARE j106_stmt;

UPDATE premium_plans SET tier = 'FREE' WHERE name = 'FREE';
UPDATE premium_plans SET tier = 'PRO', is_active = 0 WHERE name IN ('MONTHLY', 'YEARLY');

INSERT IGNORE INTO premium_plans (name, description, price, duration_days, is_active, tier) VALUES
    ('PLUS_1M', 'Plus 1 tháng · 800 CP mỗi tháng', 60000.00, 30, 1, 'PLUS'),
    ('PLUS_3M', 'Plus 3 tháng · 800 CP mỗi tháng', 165000.00, 90, 1, 'PLUS'),
    ('PRO_1M',  'Pro 1 tháng · 1.640 CP mỗi tháng', 100000.00, 30, 1, 'PRO'),
    ('PRO_3M',  'Pro 3 tháng · 1.640 CP mỗi tháng', 275000.00, 90, 1, 'PRO');

-- Bảo đảm các gói trùng tên tạo trước đó (giữ mặc định DEFAULT 'PRO') mang đúng bậc tier; không ghi đè giá/is_active.
UPDATE premium_plans SET tier = 'PLUS' WHERE name IN ('PLUS_1M', 'PLUS_3M');
UPDATE premium_plans SET tier = 'PRO'  WHERE name IN ('PRO_1M', 'PRO_3M');

-- 2. payments.proration_amount & payments.proration_extra_days
SET @j106_exists = (SELECT COUNT(*) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'payments' AND COLUMN_NAME = 'proration_amount');
SET @j106_sql = IF(@j106_exists = 0,
    'ALTER TABLE payments ADD COLUMN proration_amount DECIMAL(12,2) NOT NULL DEFAULT 0 AFTER discount_amount', 'DO 0');
PREPARE j106_stmt FROM @j106_sql; EXECUTE j106_stmt; DEALLOCATE PREPARE j106_stmt;

SET @j106_exists = (SELECT COUNT(*) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'payments' AND COLUMN_NAME = 'proration_extra_days');
SET @j106_sql = IF(@j106_exists = 0,
    'ALTER TABLE payments ADD COLUMN proration_extra_days INT UNSIGNED NOT NULL DEFAULT 0 AFTER proration_amount', 'DO 0');
PREPARE j106_stmt FROM @j106_sql; EXECUTE j106_stmt; DEALLOCATE PREPARE j106_stmt;

SET @j106_exists = (SELECT COUNT(*) FROM information_schema.TABLE_CONSTRAINTS
    WHERE CONSTRAINT_SCHEMA = DATABASE() AND TABLE_NAME = 'payments' AND CONSTRAINT_NAME = 'chk_payment_proration');
SET @j106_sql = IF(@j106_exists = 0,
    'ALTER TABLE payments ADD CONSTRAINT chk_payment_proration CHECK (proration_amount >= 0)', 'DO 0');
PREPARE j106_stmt FROM @j106_sql; EXECUTE j106_stmt; DEALLOCATE PREPARE j106_stmt;

-- 3. ai_allowance CHECK plan_kind IN ('FREE','PLUS','PRO') (chỉ thêm nếu bảng đã có và chưa có CHECK cho plan_kind)
SET @j106_tbl = (SELECT COUNT(*) FROM information_schema.TABLES
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'ai_allowance');
SET @j106_chk = (SELECT COUNT(*) FROM information_schema.TABLE_CONSTRAINTS tc
    JOIN information_schema.CHECK_CONSTRAINTS cc
      ON cc.CONSTRAINT_SCHEMA = tc.CONSTRAINT_SCHEMA AND cc.CONSTRAINT_NAME = tc.CONSTRAINT_NAME
    WHERE tc.CONSTRAINT_SCHEMA = DATABASE() AND tc.TABLE_NAME = 'ai_allowance'
      AND (tc.CONSTRAINT_NAME = 'chk_ai_allowance_plan_kind' OR cc.CHECK_CLAUSE LIKE '%plan_kind%'));
SET @j106_sql = IF(@j106_tbl > 0 AND @j106_chk = 0,
    'ALTER TABLE ai_allowance ADD CONSTRAINT chk_ai_allowance_plan_kind CHECK (plan_kind IN (''FREE'',''PLUS'',''PRO''))', 'DO 0');
PREPARE j106_stmt FROM @j106_sql; EXECUTE j106_stmt; DEALLOCATE PREPARE j106_stmt;

SET SQL_SAFE_UPDATES = @j106_old_safe_updates;
