-- ADR-0111 (Naveen, 2026-12-21): the trader's own levels drawn on the chart. A Telegram alert when
-- price reaches one, and the AI's market read lists them as "Your level at X".

CREATE TABLE user_level (
    id               BIGSERIAL   PRIMARY KEY,
    user_id          UUID        NOT NULL REFERENCES app_user (id) ON DELETE CASCADE,
    symbol           TEXT        NOT NULL,
    price            NUMERIC     NOT NULL,
    note             TEXT,
    created_at       TIMESTAMPTZ NOT NULL,
    updated_at       TIMESTAMPTZ NOT NULL,
    last_reached_at  TIMESTAMPTZ,
    CONSTRAINT user_level_price_ck CHECK (price > 0),
    CONSTRAINT user_level_note_len_ck CHECK (note IS NULL OR char_length(note) <= 60)
);

CREATE INDEX user_level_user_symbol_idx ON user_level (user_id, symbol);

COMMENT ON TABLE user_level IS
  'Why: the trader often sees a price that matters before any rule does (an old high, a level a '
  'news story named). One row per horizontal level the trader drew on an instrument''s chart: an '
  'alert fires when price reaches it, and the AI''s market read lists it as the trader''s level.';
COMMENT ON COLUMN user_level.note IS 'Optional label the trader typed, at most 60 characters.';
COMMENT ON COLUMN user_level.last_reached_at IS
  'When price last reached the level and an alert was due; alerts wait 30 minutes between touches.';
