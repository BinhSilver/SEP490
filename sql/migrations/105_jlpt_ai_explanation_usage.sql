-- Usage ledger for JLPT AI explanations. Pro allowance: 80 included uses per calendar month.
CREATE TABLE IF NOT EXISTS jlpt_ai_explanation_usage (
    id                 BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    user_id            BIGINT UNSIGNED NOT NULL,
    usage_month        DATE NOT NULL,
    included_in_plan   BOOLEAN NOT NULL DEFAULT FALSE,
    created_at         DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    KEY idx_jlpt_ai_usage_month (user_id, usage_month, included_in_plan),
    CONSTRAINT fk_jlpt_ai_usage_user FOREIGN KEY (user_id)
        REFERENCES users(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;