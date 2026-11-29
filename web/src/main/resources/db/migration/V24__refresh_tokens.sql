-- =============================================================================
-- V24 (Faza 2): rotacja tokenów odświeżania (refresh token rotation).
-- Surowy token NIGDY nie trafia do bazy – przechowujemy wyłącznie SHA-256.
-- Wykrycie ponownego użycia (reuse) unieważnia całą rodzinę tokenów
-- (token_family), co przerywa ewentualny atak kradzieżą tokena.
-- =============================================================================

CREATE TABLE refresh_tokens
(
    id               BIGSERIAL PRIMARY KEY,
    user_id          BIGINT                   NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    token_family     UUID                     NOT NULL,
    token_hash       VARCHAR(64)              NOT NULL UNIQUE,
    expires_at       TIMESTAMP WITH TIME ZONE NOT NULL,
    created_at       TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    revoked_at       TIMESTAMP WITH TIME ZONE,
    replaced_by_hash VARCHAR(64),
    user_agent       VARCHAR(255),
    ip_hash          VARCHAR(64)
);

CREATE INDEX ix_refresh_tokens_user   ON refresh_tokens (user_id);
CREATE INDEX ix_refresh_tokens_family ON refresh_tokens (token_family);
