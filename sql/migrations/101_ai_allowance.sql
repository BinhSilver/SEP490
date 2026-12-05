-- [JLAS-AIBAR-01] Ví dung lượng AI và sổ trừ/hoàn theo thao tác.
CREATE TABLE IF NOT EXISTS ai_allowance (
    user_id BIGINT UNSIGNED NOT NULL PRIMARY KEY,
    plan_kind VARCHAR(4) NOT NULL,
    period_start DATETIME(6) NULL,
    points_used INT NOT NULL DEFAULT 0,
    earned_cp_used INT NOT NULL DEFAULT 0,
    purchased_cp INT NOT NULL DEFAULT 0,
    legacy_until DATETIME(6) NULL,
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    CONSTRAINT fk_ai_allowance_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS ai_allowance_charge (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT PRIMARY KEY,
    user_id BIGINT UNSIGNED NOT NULL,
    feature VARCHAR(32) NOT NULL,
    reference_type VARCHAR(24) NOT NULL,
    reference_id VARCHAR(80) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    period_start DATETIME(6) NOT NULL,
    points_bar INT NOT NULL,
    cp_earned INT NOT NULL,
    cp_purchased INT NOT NULL,
    unit_points INT NOT NULL,
    refunded_points INT NOT NULL DEFAULT 0,
    status VARCHAR(10) NOT NULL DEFAULT 'CHARGED',
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    refunded_at DATETIME(6) NULL,
    active_video_id BIGINT UNSIGNED NULL,
    client_request_id CHAR(36) NULL,
    completed_units INT NOT NULL DEFAULT 0,
    UNIQUE KEY uk_ai_allowance_operation (user_id, feature, reference_type, reference_id),
    UNIQUE KEY uk_ai_allowance_question_job (active_video_id),
    UNIQUE KEY uk_ai_allowance_video_request (user_id, client_request_id),
    CONSTRAINT fk_ai_allowance_charge_user FOREIGN KEY (user_id) REFERENCES ai_allowance(user_id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
