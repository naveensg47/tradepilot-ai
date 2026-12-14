-- Two-step sign-in with an authenticator app (ADR-0054): the shared secret per account and the
-- one-time recovery codes handed out when it is switched on.

CREATE TABLE user_two_factor (
    user_id        UUID        PRIMARY KEY REFERENCES app_user (id) ON DELETE CASCADE,
    secret_cipher  TEXT        NOT NULL,
    enabled_at     TIMESTAMPTZ,
    last_used_step BIGINT      NOT NULL DEFAULT 0,
    created_at     TIMESTAMPTZ NOT NULL
);

COMMENT ON TABLE user_two_factor IS
  'Why: a password alone is one leak away from someone else controlling a trading account. '
  'Two-step sign-in also asks for a six-digit code from the trader''s phone, and the server needs '
  'the shared authenticator secret to check it. Stored AES-GCM encrypted with TRADEPILOT_2FA_KEY.';
COMMENT ON COLUMN user_two_factor.secret_cipher IS 'Encrypted secret: v1: + Base64(IV + ciphertext).';
COMMENT ON COLUMN user_two_factor.enabled_at IS
  'When the first correct code switched it on; null while setup is unfinished (sign-in unaffected).';
COMMENT ON COLUMN user_two_factor.last_used_step IS
  'Last 30-second step a code was accepted for; a code for this step or earlier is refused (replay).';

CREATE TABLE user_recovery_code (
    user_id   UUID        NOT NULL REFERENCES app_user (id) ON DELETE CASCADE,
    code_hash CHAR(64)    NOT NULL,
    used_at   TIMESTAMPTZ,
    PRIMARY KEY (user_id, code_hash)
);

COMMENT ON TABLE user_recovery_code IS
  'Why: a lost or reset phone must not lock the trader out of their own account (and kill switch). '
  'Each code works once. Only the SHA-256 is kept, so a database leak does not reveal them.';
