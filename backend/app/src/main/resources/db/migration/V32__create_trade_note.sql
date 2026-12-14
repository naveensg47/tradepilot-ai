-- Trade journal notes (ADR-0056): the trader's own words on a trade, fed into the nightly review.

CREATE TABLE trade_note (
    trade_id   BIGINT      PRIMARY KEY REFERENCES trade (id) ON DELETE CASCADE,
    user_id    UUID        NOT NULL REFERENCES app_user (id) ON DELETE CASCADE,
    note       TEXT        NOT NULL,
    tags       TEXT[]      NOT NULL DEFAULT '{}',
    updated_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT trade_note_length_ck CHECK (char_length(note) <= 1000)
);

CREATE INDEX trade_note_user_idx ON trade_note (user_id, updated_at DESC);

COMMENT ON TABLE trade_note IS
  'Why: a trade journal. The numbers say what happened; only the trader can say what they saw '
  '("stopped out by a news spike", "entry was late"). Notes show on the trade and are read by the '
  'nightly review, so the AI learns from them. One note per trade, editable; tags group lessons.';
COMMENT ON COLUMN trade_note.tags IS 'Short labels chosen by the trader, for example news, late-entry, good-exit.';
