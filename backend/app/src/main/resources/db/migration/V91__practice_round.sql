-- ADR-0205: one hidden past day to practise on each day.

CREATE TABLE practice_round (
    id           BIGSERIAL   PRIMARY KEY,
    user_id      UUID        NOT NULL REFERENCES app_user (id),
    account      TEXT        NOT NULL,
    practice_day DATE        NOT NULL,
    market       TEXT        NOT NULL,
    day          DATE        NOT NULL,
    created_at   TIMESTAMPTZ NOT NULL,
    CONSTRAINT practice_round_once UNIQUE (user_id, account, practice_day),
    CONSTRAINT practice_round_account_ck CHECK (account IN ('DELTA', 'ZERODHA'))
);

COMMENT ON TABLE practice_round IS
  'Why: the morning practice gives one hidden past day per account and day. Storing the pick keeps a '
  'reload from offering a nicer day, and keeps the day out of the other hidden games. The result is '
  'the past_day_game of the same market and day; without one the round was not finished (ADR-0205).';
COMMENT ON COLUMN practice_round.practice_day IS 'Calendar day in India on which the round was started.';
COMMENT ON COLUMN practice_round.day IS 'The past day that is traded.';
