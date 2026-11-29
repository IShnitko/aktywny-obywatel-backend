-- =============================================================================
-- V25 (Faza 2): poziom zaufania konta (trust_level) + powiązanie tożsamości
-- zewnętrznej (OIDC: Login.gov.pl / mObywatel / Nasz Wrocław).
-- EMAIL_VERIFIED – domyślny poziom (konto aktywowane e-mailem),
-- IDENTITY_VERIFIED – konto powiązane z zewnętrzną tożsamością (sub providera).
-- =============================================================================

ALTER TABLE users ADD COLUMN trust_level VARCHAR(40) NOT NULL DEFAULT 'EMAIL_VERIFIED';

ALTER TABLE users ADD COLUMN oidc_provider VARCHAR(64);
ALTER TABLE users ADD COLUMN oidc_subject  VARCHAR(255);

-- Jeden podmiot zewnętrzny (sub) może być powiązany z co najwyżej jednym kontem;
-- konta lokalne bez OIDC mają NULL, więc częściowy indeks je pomija.
CREATE UNIQUE INDEX ux_users_oidc_subject ON users (oidc_subject) WHERE oidc_subject IS NOT NULL;
