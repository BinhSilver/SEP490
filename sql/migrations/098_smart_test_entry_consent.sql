-- [JLAS-W0108] 2026-11-28: explicit, attempt-scoped Smart Test proposals. Re-runnable.
-- Apply locally/deploy through the normal DB release process; never executed by startup.
CREATE TABLE IF NOT EXISTS jpath_entry_consent (
    attempt_id BIGINT NOT NULL PRIMARY KEY,
    user_id BIGINT NOT NULL,
    reinforcement BOOLEAN NULL,
    extra_skill_day BOOLEAN NULL,
    INDEX ix_jpath_entry_consent_user (user_id)
);
