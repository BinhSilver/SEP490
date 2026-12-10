-- [JLAS-AIBAR-02] Lưu lịch sử hoàn tất và lượt tạo lại phụ đề đang giữ chỗ.
CREATE TABLE IF NOT EXISTS shadowing_subtitle_regeneration (
    video_id BIGINT UNSIGNED NOT NULL PRIMARY KEY,
    completed_before BOOLEAN NOT NULL DEFAULT FALSE,
    full_failed BOOLEAN NOT NULL DEFAULT FALSE,
    request_id CHAR(36) NULL,
    kind VARCHAR(4) NULL,
    started_at DATETIME(6) NULL,
    CONSTRAINT fk_shadowing_subtitle_regen_video FOREIGN KEY (video_id)
        REFERENCES video(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

INSERT IGNORE INTO shadowing_subtitle_regeneration (video_id, completed_before)
SELECT id, TRUE FROM video
WHERE status IN ('READY', 'DRAFT') OR processing_step = 'DONE' OR visibility = 'PUBLIC';
