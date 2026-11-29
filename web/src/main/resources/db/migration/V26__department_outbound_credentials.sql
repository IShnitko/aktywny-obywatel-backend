-- =============================================================================
-- V26 (Faza 2): szyfrowane dane uwierzytelniające wychodzące instytucji.
-- Wartość szyfrowana AES-256-GCM, format: v{keyVersion}:{iv}:{ciphertext}
-- (base64url); wersja klucza jest częścią wartości, co pozwala rotować klucze
-- (security.credentials.keys.v{n}) bez migracji danych.
-- Surowe dane NIGDY nie wracają przez DTO – zapis wyłącznie przez
-- RoutingAdminService.setOutboundCredentials, odczyt tylko do podpisania
-- żądania PUSH.
-- =============================================================================

ALTER TABLE departments ADD COLUMN outbound_credentials_enc TEXT;
