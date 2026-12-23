-- [JLAS-W0108] Store a pending additional JLPT survey without replacing the learner's committed survey.
CREATE TABLE IF NOT EXISTS jpath_add_draft (
    user_id BIGINT UNSIGNED NOT NULL PRIMARY KEY,
    survey_json TEXT NOT NULL,
    preference_json TEXT NOT NULL,
    review_choice VARCHAR(10) NULL,
    updated_at DATETIME(6) NOT NULL,
    CONSTRAINT fk_jpath_add_draft_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
