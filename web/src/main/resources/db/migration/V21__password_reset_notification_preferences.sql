ALTER TABLE users
    ADD COLUMN created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP;

CREATE TABLE password_reset_token
(
    id         BIGSERIAL PRIMARY KEY,
    token_hash VARCHAR(64) NOT NULL UNIQUE,
    expires_at TIMESTAMP WITH TIME ZONE NOT NULL,
    user_id    BIGINT NOT NULL UNIQUE REFERENCES users (id) ON DELETE CASCADE
);

CREATE TABLE user_notification_preferences
(
    user_id               BIGINT PRIMARY KEY REFERENCES users (id) ON DELETE CASCADE,
    channel_push          BOOLEAN NOT NULL DEFAULT FALSE,
    channel_in_app        BOOLEAN NOT NULL DEFAULT TRUE,
    event_status_change   BOOLEAN NOT NULL DEFAULT TRUE,
    event_authority_reply BOOLEAN NOT NULL DEFAULT TRUE,
    event_weekly_digest   BOOLEAN NOT NULL DEFAULT FALSE
);
