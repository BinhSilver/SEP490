-- [JLAS-W0108] Smart Test warm-up library (28/11/2026): one row per path and weak base skill.
CREATE TABLE IF NOT EXISTS jpath_warmup (
    path_id BIGINT NOT NULL,
    skill VARCHAR(8) NOT NULL,
    level VARCHAR(2) NOT NULL,
    status VARCHAR(8) NOT NULL DEFAULT 'PENDING',
    attempts INT NOT NULL DEFAULT 0,
    extra_left INT NULL,
    declined_lower BOOLEAN NOT NULL DEFAULT FALSE,
    best_pct INT NULL,
    last_day DATE NULL,
    used_codes TEXT NULL,
    started_on DATE NOT NULL,
    passed_at DATETIME NULL,
    PRIMARY KEY (path_id, skill)
);
