-- [JLAS-AIBAR-06] Lưu phần CP mua đã dùng. Phần CP học được = credit_paid - cp_purchased.
CREATE TABLE IF NOT EXISTS shadowing_create_credit_source (
    video_id BIGINT UNSIGNED NOT NULL,
    cp_purchased INT UNSIGNED NOT NULL,
    PRIMARY KEY (video_id),
    CONSTRAINT fk_shadowing_create_credit_source_charge FOREIGN KEY (video_id)
        REFERENCES shadowing_create_charge(video_id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
