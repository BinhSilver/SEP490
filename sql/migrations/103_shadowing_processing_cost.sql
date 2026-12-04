-- [JLAS-AIBAR-03] Mốc đã nhận kết quả xử lý theo khoản tạo video hoặc lượt tạo lại.
CREATE TABLE IF NOT EXISTS shadowing_processing_cost (
    video_id BIGINT UNSIGNED NOT NULL,
    operation_id VARCHAR(36) NOT NULL,
    incurred_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (video_id, operation_id),
    CONSTRAINT fk_shadowing_processing_cost_video FOREIGN KEY (video_id)
        REFERENCES video(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
