-- =============================================================================
-- V19: moduł community – konsultacje, dyskusja, inicjatywy, moderacja (rozdz. 4)
-- Wszystkie tabele modułu mają prefiks community_ (WNF-42); schemat wyłącznie
-- przez migracje Flyway (WNF-43).
-- =============================================================================

-- Rola moderatora nadawana przez administratora (WF-80)
ALTER TABLE users ADD COLUMN IF NOT EXISTS is_moderator BOOLEAN NOT NULL DEFAULT FALSE;

-- Polityka samoorganizacji kategorii (WF-34, tabela 4.1)
CREATE TABLE community_category_policy (
    category_code VARCHAR(50) PRIMARY KEY,
    level         VARCHAR(40) NOT NULL,
    updated_by    BIGINT,
    updated_at    TIMESTAMP
);

-- Konsultacja mieszkańców dla zgłoszenia (WF-35…WF-41)
CREATE TABLE community_consultation (
    id                   BIGSERIAL PRIMARY KEY,
    complaint_id         BIGINT      NOT NULL UNIQUE,
    category_code        VARCHAR(50),
    complaint_author_id  BIGINT,
    status               VARCHAR(40) NOT NULL,
    result               VARCHAR(40) NOT NULL,
    policy_level         VARCHAR(40),
    started_at           TIMESTAMP,
    closes_at            TIMESTAMP,
    closed_at            TIMESTAMP,
    blocked_by_objection BOOLEAN     NOT NULL DEFAULT FALSE,
    objection_reason     TEXT,
    version              BIGINT
);

-- Głos w konsultacji: jeden na osobę, idempotentny (WF-36, WNF-21)
CREATE TABLE community_consultation_vote (
    id              BIGSERIAL PRIMARY KEY,
    consultation_id BIGINT      NOT NULL REFERENCES community_consultation (id) ON DELETE CASCADE,
    user_id         BIGINT      NOT NULL,
    vote_option     VARCHAR(40) NOT NULL,
    voted_at        TIMESTAMP,
    updated_at      TIMESTAMP,
    CONSTRAINT ux_community_vote UNIQUE (consultation_id, user_id)
);

-- Dyskusja zgłoszenia (WF-42…WF-51, WNF-20)
CREATE TABLE community_message (
    id          BIGSERIAL PRIMARY KEY,
    complaint_id BIGINT      NOT NULL,
    author_id   BIGINT,
    type        VARCHAR(20) NOT NULL,
    content     TEXT,
    reply_to_id BIGINT,
    hidden      BOOLEAN     NOT NULL DEFAULT FALSE,
    edited      BOOLEAN     NOT NULL DEFAULT FALSE,
    deleted     BOOLEAN     NOT NULL DEFAULT FALSE,
    pinned      BOOLEAN     NOT NULL DEFAULT FALSE,
    created_at  TIMESTAMP,
    updated_at  TIMESTAMP
);
CREATE INDEX idx_community_message_complaint_created
    ON community_message (complaint_id, created_at);

-- Inicjatywa mieszkańców (WF-52…WF-69, tabela 4.2)
CREATE TABLE community_initiative (
    id               BIGSERIAL PRIMARY KEY,
    complaint_id     BIGINT      NOT NULL,
    organizer_id     BIGINT      NOT NULL,
    title            VARCHAR(255),
    description      VARCHAR(2000),
    starts_at        TIMESTAMP   NOT NULL,
    duration_minutes INTEGER,
    lat              DOUBLE PRECISION,
    lon              DOUBLE PRECISION,
    meeting_place    VARCHAR(255),
    min_participants INTEGER     NOT NULL,
    max_participants INTEGER,
    state            VARCHAR(40) NOT NULL,
    reminder_sent_at TIMESTAMP,
    version          BIGINT,
    created_at       TIMESTAMP,
    updated_at       TIMESTAMP
);

-- Jedna aktywna inicjatywa na zgłoszenie (WF-53) – częściowy indeks unikalny
CREATE UNIQUE INDEX ux_community_initiative_active
    ON community_initiative (complaint_id)
    WHERE state IN ('PROPONOWANA', 'ZBIERANIE_UCZESTNIKOW', 'POTWIERDZONA',
                    'W_TRAKCIE', 'OCZEKUJE_NA_WERYFIKACJE');
CREATE INDEX idx_community_initiative_state_start
    ON community_initiative (state, starts_at);

-- Ankieta udziału (WF-56…WF-60, WNF-21)
CREATE TABLE community_participation (
    id             BIGSERIAL PRIMARY KEY,
    initiative_id  BIGINT      NOT NULL REFERENCES community_initiative (id) ON DELETE CASCADE,
    user_id        BIGINT      NOT NULL,
    answer         VARCHAR(10) NOT NULL,
    needs_reconfirm BOOLEAN    NOT NULL DEFAULT FALSE,
    waitlisted     BOOLEAN     NOT NULL DEFAULT FALSE,
    declared_at    TIMESTAMP,
    updated_at     TIMESTAMP,
    CONSTRAINT ux_community_participation UNIQUE (initiative_id, user_id)
);

-- Zasoby i deklaracje „co przyniosę” (WF-63)
CREATE TABLE community_resource (
    id            BIGSERIAL PRIMARY KEY,
    initiative_id BIGINT      NOT NULL REFERENCES community_initiative (id) ON DELETE CASCADE,
    name          VARCHAR(255) NOT NULL,
    quantity      INTEGER     NOT NULL
);

CREATE TABLE community_pledge (
    id          BIGSERIAL PRIMARY KEY,
    resource_id BIGINT NOT NULL REFERENCES community_resource (id) ON DELETE CASCADE,
    user_id     BIGINT NOT NULL,
    quantity    INTEGER NOT NULL,
    CONSTRAINT ux_community_pledge UNIQUE (resource_id, user_id)
);

-- Raport zakończenia i zdjęcia „po” (WF-66)
CREATE TABLE community_completion_report (
    id                 BIGSERIAL PRIMARY KEY,
    initiative_id      BIGINT      NOT NULL REFERENCES community_initiative (id) ON DELETE CASCADE,
    organizer_id       BIGINT      NOT NULL,
    description        VARCHAR(2000),
    actual_participants INTEGER    NOT NULL DEFAULT 0,
    created_at         TIMESTAMP
);

CREATE TABLE community_report_photo (
    report_id  BIGINT       NOT NULL REFERENCES community_completion_report (id) ON DELETE CASCADE,
    photo_keys VARCHAR(500)
);

-- Potwierdzenia i kwestionowanie wyniku (WF-67, WF-69)
CREATE TABLE community_verification (
    id         BIGSERIAL PRIMARY KEY,
    report_id  BIGINT      NOT NULL REFERENCES community_completion_report (id) ON DELETE CASCADE,
    user_id    BIGINT      NOT NULL,
    decision   VARCHAR(20) NOT NULL,
    created_at TIMESTAMP,
    CONSTRAINT ux_community_verification UNIQUE (report_id, user_id)
);

-- Akceptacja zasad bezpieczeństwa (WF-55)
CREATE TABLE community_safety_acceptance (
    id            BIGSERIAL PRIMARY KEY,
    user_id       BIGINT      NOT NULL,
    rules_version VARCHAR(50) NOT NULL,
    accepted_at   TIMESTAMP,
    CONSTRAINT ux_community_safety UNIQUE (user_id, rules_version)
);

-- Zgłoszenia nadużyć (WF-75, WF-76)
CREATE TABLE community_content_report (
    id            BIGSERIAL PRIMARY KEY,
    reporter_id   BIGINT      NOT NULL,
    target        VARCHAR(20) NOT NULL,
    message_id    BIGINT,
    initiative_id BIGINT,
    reason        TEXT,
    status        VARCHAR(20) NOT NULL,
    created_at    TIMESTAMP,
    decided_at    TIMESTAMP,
    decided_by    BIGINT
);

-- Dziennik działań moderacyjnych (WF-79)
CREATE TABLE community_moderation_action (
    id           BIGSERIAL PRIMARY KEY,
    moderator_id BIGINT      NOT NULL,
    action       VARCHAR(40) NOT NULL,
    target_type  VARCHAR(30),
    target_id    BIGINT,
    reason       TEXT,
    performed_at TIMESTAMP
);

-- Blokady funkcji społecznościowych (WF-78)
CREATE TABLE community_ban (
    id         BIGSERIAL PRIMARY KEY,
    user_id    BIGINT NOT NULL,
    until      TIMESTAMP,
    reason     TEXT,
    created_at TIMESTAMP,
    created_by BIGINT
);

-- Nadpisania parametrów modułu (WF-81, WNF-46)
CREATE TABLE community_config (
    param_key   VARCHAR(100) PRIMARY KEY,
    param_value VARCHAR(255)
);

-- Domyślne poziomy samoorganizacji kategorii (tabela 4.1 pracy)
INSERT INTO community_category_policy (category_code, level) VALUES
    ('cleaning',        'ALLOWED'),
    ('greenery',        'CONDITIONAL'),
    ('illegal-dumping', 'CONDITIONAL'),
    ('waterways',       'CONDITIONAL'),
    ('transport',       'EXCLUDED'),
    ('water',           'EXCLUDED'),
    ('roads',           'EXCLUDED'),
    ('power-outage',    'EXCLUDED'),
    ('waste-burning',   'EXCLUDED'),
    ('parking',         'EXCLUDED'),
    ('no-entry',        'EXCLUDED'),
    ('animals',         'EXCLUDED'),
    ('hate-speech',     'EXCLUDED'),
    ('railway',         'EXCLUDED'),
    ('other',           'MODERATOR_DECISION');
