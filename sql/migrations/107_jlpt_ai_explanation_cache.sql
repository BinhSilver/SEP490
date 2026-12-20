-- Bảng lưu lời giải AI cho câu hỏi JLPT để tái sử dụng qua các lần khởi động lại app.
-- Mỗi người xem vẫn trả 2 CP một lần duy nhất cho mỗi câu qua ai_allowance_charge.
CREATE TABLE IF NOT EXISTS jlpt_ai_explanation_cache (
    question_id      BIGINT UNSIGNED NOT NULL,
    explanation_text MEDIUMTEXT NOT NULL,
    correct_choice   INT NOT NULL,
    model            VARCHAR(120) NULL,
    created_at       DATETIME(6) NOT NULL,
    PRIMARY KEY (question_id),
    CONSTRAINT fk_jlpt_ai_explain_cache_question FOREIGN KEY (question_id)
        REFERENCES jlpt_question(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
