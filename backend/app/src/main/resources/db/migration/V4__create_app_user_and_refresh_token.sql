-- Accounts and sessions for Spring Security (ADR-0009). Passwords and refresh tokens are never
-- stored in plain text: password_hash is a BCrypt hash, token_hash is a SHA-256 of a random token.

CREATE TABLE app_user (
    id            UUID        PRIMARY KEY,
    email         TEXT        NOT NULL,
    password_hash TEXT        NOT NULL,
    role          TEXT        NOT NULL,
    status        TEXT        NOT NULL,
    created_at    TIMESTAMPTZ NOT NULL,
    CONSTRAINT app_user_email_uq UNIQUE (email),
    CONSTRAINT app_user_email_lowercase CHECK (email = lower(email)),
    CONSTRAINT app_user_role_ck CHECK (role IN ('USER', 'ADMIN')),
    CONSTRAINT app_user_status_ck CHECK (status IN ('ACTIVE', 'DISABLED'))
);

COMMENT ON TABLE app_user IS
  'Why: one row per person who can sign in. Spring Security looks the user up here at login and '
  'checks the password hash; later phases hang per-user settings, exchange keys and risk limits '
  'off this id. Named app_user because "user" is a reserved word in PostgreSQL.';
COMMENT ON COLUMN app_user.email IS 'Login name, stored lower-case so lookups are case-insensitive.';
COMMENT ON COLUMN app_user.password_hash IS 'Spring Security DelegatingPasswordEncoder value, e.g. {bcrypt}$2a$...';
COMMENT ON COLUMN app_user.status IS 'DISABLED users cannot log in or refresh tokens.';

CREATE TABLE refresh_token (
    id          UUID        PRIMARY KEY,
    user_id     UUID        NOT NULL REFERENCES app_user (id) ON DELETE CASCADE,
    family_id   UUID        NOT NULL,
    token_hash  TEXT        NOT NULL,
    created_at  TIMESTAMPTZ NOT NULL,
    expires_at  TIMESTAMPTZ NOT NULL,
    revoked_at  TIMESTAMPTZ,
    CONSTRAINT refresh_token_hash_uq UNIQUE (token_hash)
);

CREATE INDEX refresh_token_user_idx ON refresh_token (user_id);
CREATE INDEX refresh_token_family_idx ON refresh_token (family_id);

COMMENT ON TABLE refresh_token IS
  'Why: access tokens (JWT) live only 15 minutes and cannot be revoked, so long sessions use '
  'refresh tokens that the server can revoke. Each use rotates the token; presenting an already '
  'used token means it was stolen, so the whole family (login session) is revoked.';
COMMENT ON COLUMN refresh_token.family_id IS 'All tokens rotated from one login share this id.';
COMMENT ON COLUMN refresh_token.token_hash IS 'SHA-256 (hex) of the token; the token itself is never stored.';
COMMENT ON COLUMN refresh_token.revoked_at IS 'Set when the token is rotated, logged out or its family is revoked.';
