ALTER TABLE departments
    ADD COLUMN integration_type VARCHAR(32) NOT NULL DEFAULT 'REST_PUSH',
    ADD COLUMN oauth_token_url VARCHAR(500),
    ADD COLUMN oauth_client_id VARCHAR(255),
    ADD COLUMN oauth_secret_reference VARCHAR(255),
    ADD COLUMN oauth_scope VARCHAR(255),
    ADD COLUMN open311_service_code VARCHAR(100);
