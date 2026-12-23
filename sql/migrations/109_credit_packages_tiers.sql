-- Bộ 6 gói nạp CP mới (10.000 đ – 500.000 đ) và ngừng bán gói CP 500 cũ.
-- Không xoá CP 500 để giữ khoá ngoại từ bảng payments. Chạy lại được nhiều lần.
SET NAMES utf8mb4;
SET @j109_old_safe_updates = @@SQL_SAFE_UPDATES;
SET SQL_SAFE_UPDATES = 0;

INSERT IGNORE INTO credit_packages (name, description, credit_amount, price, is_active) VALUES
    ('CP 100',  '100 CP',                     100,  10000.00,  1),
    ('CP 210',  '200 CP + 10 tặng thêm',      210,  20000.00,  1),
    ('CP 550',  '500 CP + 50 tặng thêm',      550,  50000.00,  1),
    ('CP 1200', '1.000 CP + 200 tặng thêm',   1200, 100000.00, 1),
    ('CP 2500', '2.000 CP + 500 tặng thêm',   2500, 200000.00, 1),
    ('CP 6500', '5.000 CP + 1.500 tặng thêm', 6500, 500000.00, 1);

UPDATE credit_packages SET is_active = 0 WHERE name = 'CP 500';
UPDATE credit_packages SET description = '100 CP' WHERE name = 'CP 100';
UPDATE credit_packages SET description = '1.000 CP + 200 tặng thêm' WHERE name = 'CP 1200';

SET SQL_SAFE_UPDATES = @j109_old_safe_updates;
