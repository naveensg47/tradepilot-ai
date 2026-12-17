-- Durable alert delivery receipts (R13): which parts of an alert Telegram already acknowledged and
-- how many tries it has had, kept while the alert is being retried. Before this the receipt lived
-- in memory (IR-07), so a restart mid-retry could send a chart twice and reset the try count.

CREATE TABLE alert_delivery_receipt (
    source      TEXT        NOT NULL,
    row_id      BIGINT      NOT NULL,
    parts       TEXT[]      NOT NULL DEFAULT '{}',
    attempts    INTEGER     NOT NULL DEFAULT 0,
    updated_at  TIMESTAMPTZ NOT NULL,
    CONSTRAINT alert_delivery_receipt_pk PRIMARY KEY (source, row_id),
    CONSTRAINT alert_delivery_receipt_attempts_ck CHECK (attempts >= 0),
    CONSTRAINT alert_delivery_receipt_parts_ck CHECK (parts <@ ARRAY['PHOTO', 'TEXT']::TEXT[])
);

COMMENT ON TABLE alert_delivery_receipt IS
  'Why: an alert with a chart goes out in two parts (picture, then text). When one part fails and '
  'the alert is retried, possibly after a restart, this row says what already went out so the '
  'retry sends only what is missing, and how many tries are used. Holds no message text, chat id '
  'or token. The row is deleted once the alert is delivered or given up (ADR-0065, R13).';
COMMENT ON COLUMN alert_delivery_receipt.source IS 'Feed source, for example TRADE_STEPS (FeedSource).';
COMMENT ON COLUMN alert_delivery_receipt.row_id IS 'The source row the alert was made from.';
COMMENT ON COLUMN alert_delivery_receipt.parts IS 'Parts Telegram acknowledged: PHOTO, TEXT.';
