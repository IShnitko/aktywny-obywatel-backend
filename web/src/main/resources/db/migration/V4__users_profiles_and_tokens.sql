CREATE TABLE IF NOT EXISTS user_profiles
(
    id                   BIGSERIAL PRIMARY KEY,
    salt                 VARCHAR(255),
    iv                   VARCHAR(255),
    number_of_iterations BIGINT,
    algorithm            VARCHAR(255),
    encrypted_data       BYTEA
);

CREATE TABLE IF NOT EXISTS users
(
    id                BIGSERIAL PRIMARY KEY,
    email             VARCHAR(255) NOT NULL UNIQUE,
    phone_number_hash VARCHAR(255) NOT NULL UNIQUE,
    password_hash     VARCHAR(255) NOT NULL,
    is_verified       BOOLEAN      NOT NULL DEFAULT FALSE,
    is_admin          BOOLEAN      NOT NULL DEFAULT FALSE,
    profile_id        BIGINT UNIQUE REFERENCES user_profiles (id)
);

CREATE TABLE IF NOT EXISTS verification_token
(
    id         BIGSERIAL PRIMARY KEY,
    token      VARCHAR(255),
    expires_at TIMESTAMP WITH TIME ZONE,
    user_id    BIGINT NOT NULL UNIQUE REFERENCES users (id)
);