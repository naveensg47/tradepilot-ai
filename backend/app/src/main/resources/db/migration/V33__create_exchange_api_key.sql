-- Exchange API key saved in Settings (ADR-0057), stored encrypted. When a row exists it signs
-- Delta requests instead of DELTA_API_KEY / DELTA_API_SECRET from .env.

CREATE TABLE exchange_api_key (
    user_id           UUID        PRIMARY KEY REFERENCES app_user (id) ON DELETE CASCADE,
    exchange          VARCHAR(16) NOT NULL DEFAULT 'DELTA',
    api_key_cipher    TEXT        NOT NULL,
    api_secret_cipher TEXT        NOT NULL,
    key_hint          VARCHAR(8)  NOT NULL,
    created_at        TIMESTAMPTZ NOT NULL,
    CONSTRAINT exchange_api_key_exchange_check CHECK (exchange IN ('DELTA'))
);

COMMENT ON TABLE exchange_api_key IS
  'Why: the trader should be able to add or change the exchange key from the app, without editing '
  '.env and restarting, and each account needs its own key once there is more than one trader. '
  'Key and secret are AES-GCM encrypted with TRADEPILOT_ENCRYPTION_KEY, so a database backup '
  'alone cannot place trades.';
COMMENT ON COLUMN exchange_api_key.api_key_cipher IS 'Encrypted API key: v1: + Base64(IV + ciphertext).';
COMMENT ON COLUMN exchange_api_key.api_secret_cipher IS 'Encrypted API secret, same format.';
COMMENT ON COLUMN exchange_api_key.key_hint IS
  'Last four characters of the API key, in clear, so Settings can show which key is saved.';
