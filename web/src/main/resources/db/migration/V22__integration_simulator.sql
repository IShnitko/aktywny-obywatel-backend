-- Scenariusz S7: tabele integracji z systemami zewnętrznymi instytucji.
-- integration_outbox  — rejestr dostarczeń (outbox, WF-89): każda próba doręczenia
--                       (REST PUSH / REST PULL / EMAIL) z kluczem idempotencji (WF-87).
-- external_cases      — skrzynka zewnętrzna instytucji: sprawy zarejestrowane
--                       w systemie urzędu (symulator), deduplikacja po Idempotency-Key.
-- inbound_message_log — dziennik webhooków instytucji: mapowanie zewnętrznych
--                       słowników statusów (WF-85), odrzucenia i przyczyny.
CREATE TABLE integration_outbox (
    id               BIGSERIAL    PRIMARY KEY,
    complaint_id     BIGINT       NOT NULL,
    institution_code VARCHAR(32),
    institution_name VARCHAR(255),
    channel          VARCHAR(20)  NOT NULL,
    idempotency_key  VARCHAR(100) NOT NULL,
    status           VARCHAR(30)  NOT NULL,
    attempts         INT          NOT NULL DEFAULT 0,
    last_error       TEXT,
    payload          TEXT,
    created_at       TIMESTAMP    NOT NULL,
    updated_at       TIMESTAMP
);

CREATE INDEX idx_outbox_complaint ON integration_outbox (complaint_id);
CREATE INDEX idx_outbox_institution ON integration_outbox (institution_code);

CREATE TABLE external_cases (
    id                BIGSERIAL    PRIMARY KEY,
    institution_code  VARCHAR(32)  NOT NULL,
    complaint_id      BIGINT       NOT NULL,
    idempotency_key   VARCHAR(100) NOT NULL,
    title             VARCHAR(255),
    description       TEXT,
    category          VARCHAR(100),
    address           VARCHAR(255),
    urgent            BOOLEAN      NOT NULL DEFAULT FALSE,
    payload           TEXT,
    external_status   VARCHAR(80),
    canonical_status  VARCHAR(30),
    official_response TEXT,
    received_at       TIMESTAMP    NOT NULL,
    updated_at        TIMESTAMP,
    CONSTRAINT uk_external_case_idem UNIQUE (institution_code, idempotency_key),
    CONSTRAINT uk_external_case_complaint UNIQUE (institution_code, complaint_id)
);

CREATE INDEX idx_external_case_institution ON external_cases (institution_code);

CREATE TABLE inbound_message_log (
    id               BIGSERIAL    PRIMARY KEY,
    institution_code VARCHAR(32)  NOT NULL,
    complaint_id     BIGINT,
    external_status  VARCHAR(80),
    mapped_status    VARCHAR(30),
    accepted         BOOLEAN      NOT NULL,
    reason           VARCHAR(60),
    payload          TEXT,
    source           VARCHAR(20),
    received_at      TIMESTAMP    NOT NULL
);

CREATE INDEX idx_inbound_log_institution ON inbound_message_log (institution_code);
