-- ADR-0202: the user trades a hidden past day against the strategies and the AI.

CREATE TABLE past_day_game (
    id           BIGSERIAL   PRIMARY KEY,
    user_id      UUID        NOT NULL REFERENCES app_user (id),
    market       TEXT        NOT NULL,
    day          DATE        NOT NULL,
    currency     TEXT        NOT NULL,
    orders       JSONB       NOT NULL,
    own_money    NUMERIC     NOT NULL,
    own_trades   INTEGER     NOT NULL,
    own_won      INTEGER     NOT NULL,
    rules_money  NUMERIC     NOT NULL,
    rules_trades INTEGER     NOT NULL,
    rules_won    INTEGER     NOT NULL,
    ai_money     NUMERIC,
    ai_trades    INTEGER,
    ai_won       INTEGER,
    finished_at  TIMESTAMPTZ NOT NULL,
    CONSTRAINT past_day_game_once UNIQUE (user_id, market, day),
    CONSTRAINT past_day_game_ai_ck CHECK (
        (ai_money IS NULL) = (ai_trades IS NULL) AND (ai_money IS NULL) = (ai_won IS NULL))
);

COMMENT ON TABLE past_day_game IS
  'Why: one day is luck, so the score of many hidden days is what tells who reads the market better. '
  'One row per finished day, which also keeps a day the user has seen from coming back as hidden. '
  'The results are stored because old minute prices disappear from the free feed. Apart from real '
  'and paper trades on purpose (ADR-0202).';
COMMENT ON COLUMN past_day_game.orders IS 'What the user ordered, to look at the day again.';
COMMENT ON COLUMN past_day_game.ai_money IS
  'Result of the AI on the same day; empty until it has traded it, which costs money and is optional.';
