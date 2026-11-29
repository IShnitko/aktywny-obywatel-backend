ALTER TABLE complaints
    ADD COLUMN version BIGINT NOT NULL DEFAULT 0;

ALTER TABLE users
    DROP CONSTRAINT users_email_key,
    ADD COLUMN anonymized_at TIMESTAMP WITH TIME ZONE;

CREATE UNIQUE INDEX idx_users_active_email
    ON users (email)
    WHERE anonymized_at IS NULL;

CREATE TABLE audit_log
(
    id          BIGSERIAL PRIMARY KEY,
    subject_id  BIGINT NOT NULL,
    actor_id    BIGINT,
    action      VARCHAR(100) NOT NULL,
    occurred_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_audit_log_subject_occurred
    ON audit_log (subject_id, occurred_at DESC);
