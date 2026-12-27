-- ADR-0160: history files the trader downloads from Delta and uploads to have their own trades analysed.
CREATE TABLE own_trade_file (
    user_id      UUID        NOT NULL REFERENCES app_user (id) ON DELETE CASCADE,
    kind         TEXT        NOT NULL,
    content      TEXT        NOT NULL,
    uploaded_at  TIMESTAMPTZ NOT NULL,
    PRIMARY KEY (user_id, kind),
    CONSTRAINT own_trade_file_kind_ck CHECK (kind IN ('FILLS', 'ORDERS', 'ASSETS'))
);

COMMENT ON TABLE own_trade_file IS
  'Why: the trader wants to see what their own past trades say about their habits, and to come back '
  'to it. The file is kept as uploaded, so a better check also works on files that are already here. '
  'One file per kind and account; a new upload replaces it. Kept apart from the trade table on '
  'purpose: nothing that sizes, limits or judges the autopilot may read it.';
COMMENT ON COLUMN own_trade_file.kind IS
  'FILLS, ORDERS or ASSETS: Fill History, Order History or Asset History in Delta''s Transaction Logs.';
