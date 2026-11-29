-- =============================================================================
-- V28 (Faza 5): odporna warstwa dostarczeń (Resilience4j) + konfiguracja
-- adapterów integracyjnych instytucji.
--
-- delivery              — rejestr dostarczeń (kanoniczny): jedna pozycja na parę
--                         (zgłoszenie, instytucja) z kluczem idempotencji (WF-87),
--                         kanałem/adapterem i referencją zewnętrzną (np. service
--                         request id w Open311).
-- delivery_attempt      — pojedyncza PRÓBA doręczenia (Resilience4j: Retry =
--                         wiele prób, CircuitBreaker = CIRCUIT_OPEN, TimeLimiter
--                         5 s = TIMEOUT). Pełna rozliczalność (audit trail).
-- institution_integrations — konfiguracja adaptera wychodzącego instytucji:
--                         typ adaptera (REST_PUSH / OPEN311 / TEMPLATE), autoryzacja
--                         (NONE / API_KEY / OAUTH_CC), format ładunku (JSON/XML),
--                         szablon mapowania pól i zaszyfrowane sekrety
--                         (AES-256-GCM, jak outbound_credentials_enc z V26).
-- =============================================================================

CREATE TABLE delivery (
    id               BIGSERIAL    PRIMARY KEY,
    complaint_id     BIGINT       NOT NULL,
    institution_code VARCHAR(32)  NOT NULL,
    institution_name VARCHAR(255),
    channel          VARCHAR(20)  NOT NULL,          -- REST_PUSH | REST_PULL | EMAIL | OPEN311
    adapter          VARCHAR(30),                     -- REST_PUSH | OPEN311 | TEMPLATE | EMAIL
    idempotency_key  VARCHAR(100) NOT NULL,
    status           VARCHAR(30)  NOT NULL,           -- PENDING | DELIVERED | FAILED | FALLBACK_EMAIL
    attempts         INT          NOT NULL DEFAULT 0,
    last_error       TEXT,
    external_ref     VARCHAR(255),                    -- service_request_id (Open311) / id sprawy urzędu
    external_status  VARCHAR(80),                     -- ostatni status w słowniku zewnętrznym instytucji
    created_at       TIMESTAMP    NOT NULL,
    updated_at       TIMESTAMP,
    CONSTRAINT uk_delivery_idem UNIQUE (institution_code, idempotency_key)
);

CREATE INDEX idx_delivery_complaint ON delivery (complaint_id);
CREATE INDEX idx_delivery_institution ON delivery (institution_code);
CREATE INDEX idx_delivery_poll ON delivery (channel, status);

CREATE TABLE delivery_attempt (
    id           BIGSERIAL    PRIMARY KEY,
    delivery_id  BIGINT       NOT NULL,
    attempt_no   INT          NOT NULL,
    outcome      VARCHAR(30)  NOT NULL,               -- SUCCESS | FAILED | TIMEOUT | CIRCUIT_OPEN | FALLBACK_EMAIL
    status_code  INT,                                 -- HTTP status lub NULL przy transporcie/timeout
    detail       TEXT,                                -- opis błędu / odpowiedzi
    duration_ms  BIGINT,
    attempted_at TIMESTAMP    NOT NULL,
    CONSTRAINT fk_delivery_attempt_delivery FOREIGN KEY (delivery_id) REFERENCES delivery (id)
);

CREATE INDEX idx_delivery_attempt_delivery ON delivery_attempt (delivery_id);

CREATE TABLE institution_integrations (
    id                  BIGSERIAL    PRIMARY KEY,
    department_id       BIGINT       NOT NULL,
    adapter_type        VARCHAR(30)  NOT NULL DEFAULT 'REST_PUSH',  -- REST_PUSH | OPEN311 | TEMPLATE | EMAIL
    auth_type           VARCHAR(30)  NOT NULL DEFAULT 'API_KEY',    -- NONE | API_KEY | OAUTH_CC
    token_url           VARCHAR(500),                               -- OAuth 2.0 token endpoint (client_credentials)
    client_id           VARCHAR(255),
    scope               VARCHAR(255),
    payload_format      VARCHAR(10)  NOT NULL DEFAULT 'JSON',       -- JSON | XML
    mapping_template    TEXT,                                       -- szablon pól z placeholderami (nazwy pól w formacie $pole / {{pole}})
    credentials_enc     TEXT,                                       -- AES-256-GCM JSON {apiKey|clientSecret}
    poll_enabled        BOOLEAN      NOT NULL DEFAULT FALSE,        -- polling statusu (Open311)
    poll_interval_minutes INT        NOT NULL DEFAULT 60,
    updated_at          TIMESTAMP,
    CONSTRAINT uk_institution_integration_dept UNIQUE (department_id),
    CONSTRAINT fk_institution_integration_department FOREIGN KEY (department_id) REFERENCES departments (id)
);
