-- =============================================================================
-- V27 (Faza 4): niezmienny dziennik audytu (RODO/audyt), wersjonowane zgody
-- użytkowników oraz kolumny cyklu życia zgłoszeń (retencja danych).
--
-- AUDIT LOG — append-only:
--  * serwis aplikacyjny zapisuje wyłącznie nowe wpisy (bez UPDATE/DELETE);
--  * trigger bazodanowy (PostgreSQL) twardo blokuje UPDATE i DELETE —
--    gwarancja niezaprzeczalności na poziomie bazy.
-- =============================================================================

CREATE TABLE audit_log
(
    id            BIGSERIAL PRIMARY KEY,
    timestamp     TIMESTAMP(6)  NOT NULL DEFAULT NOW(),
    actor_id      BIGINT,
    actor_role    VARCHAR(32)   NOT NULL,
    action        VARCHAR(64)   NOT NULL,
    target_type   VARCHAR(64),
    target_id     VARCHAR(64),
    metadata_json TEXT,
    ip_hash       VARCHAR(64)
);

CREATE INDEX ix_audit_log_time     ON audit_log (timestamp DESC);
CREATE INDEX ix_audit_log_action   ON audit_log (action);
CREATE INDEX ix_audit_log_actor    ON audit_log (actor_id);
CREATE INDEX ix_audit_log_target   ON audit_log (target_type, target_id);

-- Append-only na poziomie bazy: żadna modyfikacja ani usunięcie wpisu audytu.
CREATE OR REPLACE FUNCTION audit_log_block_mutation() RETURNS trigger AS $$
BEGIN
    RAISE EXCEPTION 'audit_log jest append-only: % jest zabronione', TG_OP;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_audit_log_append_only
    BEFORE UPDATE OR DELETE ON audit_log
    FOR EACH ROW EXECUTE FUNCTION audit_log_block_mutation();

-- =============================================================================
-- Wersjonowane zgody użytkownika (regulamin, polityka prywatności, zasady
-- bezpieczeństwa): data + wersja dokumentu; historia akceptacji zachowana.
-- =============================================================================
CREATE TABLE user_consents
(
    id               BIGSERIAL PRIMARY KEY,
    user_id          BIGINT       NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    consent_type     VARCHAR(32)  NOT NULL,  -- TERMS_OF_SERVICE | PRIVACY_POLICY | SAFETY_RULES
    document_version VARCHAR(32)  NOT NULL,
    accepted_at      TIMESTAMP(6) NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_user_consents UNIQUE (user_id, consent_type, document_version)
);

CREATE INDEX ix_user_consents_user ON user_consents (user_id);

-- =============================================================================
-- Retencja danych zgłoszeń (Faza 4): archiwizacja RESOLVED po N dniach,
-- anonimizacja/usunięcie danych archiwalnych po M dniach.
-- =============================================================================
ALTER TABLE complaints ADD COLUMN archived    BOOLEAN    NOT NULL DEFAULT FALSE;
ALTER TABLE complaints ADD COLUMN archived_at TIMESTAMP(6);

CREATE INDEX ix_complaints_archived ON complaints (archived, archived_at);

-- =============================================================================
-- Konto anonimizowane (usuwanie konta, RODO — prawo do usunięcia, art. 17):
-- wiersz pozostaje dla spójności dyskusji/punktów, ale bez danych osobowych.
-- =============================================================================
ALTER TABLE users ADD COLUMN anonymized BOOLEAN NOT NULL DEFAULT FALSE;
