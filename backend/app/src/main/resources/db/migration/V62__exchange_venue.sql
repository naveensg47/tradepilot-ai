-- Testnet or real Delta account, chosen in the app (ADR-0109). The owner's choice, a key per
-- account, and which account each trade went to. Everything before this ran on the testnet, so
-- existing rows are TESTNET.

ALTER TABLE trading_account ADD COLUMN venue TEXT NOT NULL DEFAULT 'TESTNET';
ALTER TABLE trading_account ADD COLUMN venue_changed_at TIMESTAMPTZ;
ALTER TABLE trading_account ADD CONSTRAINT trading_account_venue_ck
    CHECK (venue IN ('TESTNET', 'LIVE'));
COMMENT ON COLUMN trading_account.venue IS
  'Which Delta account the owner trades on: TESTNET (demo money) or LIVE (real money). Switched '
  'in the app, only when no autopilot trade is open, and to LIVE only after the password.';
COMMENT ON COLUMN trading_account.venue_changed_at IS 'When the Delta account was last switched.';

-- A demo key does not work on the real exchange and the other way round, so each account has its
-- own saved key.
ALTER TABLE exchange_api_key ADD COLUMN venue TEXT NOT NULL DEFAULT 'TESTNET';
ALTER TABLE exchange_api_key ADD CONSTRAINT exchange_api_key_venue_ck
    CHECK (venue IN ('TESTNET', 'LIVE'));
ALTER TABLE exchange_api_key DROP CONSTRAINT exchange_api_key_pkey;
ALTER TABLE exchange_api_key ADD PRIMARY KEY (user_id, venue);
COMMENT ON COLUMN exchange_api_key.venue IS
  'Delta account the key belongs to: TESTNET (demo key) or LIVE (real-account key).';

-- Which account each trade went to, so testnet results never count towards the real account's
-- daily limits, and the trades list can show real-money trades apart.
ALTER TABLE trade ADD COLUMN venue TEXT NOT NULL DEFAULT 'TESTNET';
ALTER TABLE trade ADD CONSTRAINT trade_venue_ck CHECK (venue IN ('TESTNET', 'LIVE'));
COMMENT ON COLUMN trade.venue IS
  'Delta account the order was sent to: TESTNET (demo money) or LIVE (real money). Set once.';
CREATE INDEX trade_user_venue_closed_idx ON trade (user_id, venue, closed_at);
