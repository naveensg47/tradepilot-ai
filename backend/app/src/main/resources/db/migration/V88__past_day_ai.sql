-- ADR-0200: the AI trades a past day as if it were happening now, when the user asks and pays for it.

CREATE TABLE past_day_ai (
    id             BIGSERIAL   PRIMARY KEY,
    user_id        UUID        NOT NULL REFERENCES app_user (id),
    market         TEXT        NOT NULL,
    day            DATE        NOT NULL,
    every_minutes  INTEGER     NOT NULL CHECK (every_minutes > 0),
    questions      INTEGER     NOT NULL CHECK (questions > 0),
    status         TEXT        NOT NULL,
    model          TEXT        NOT NULL,
    version        TEXT        NOT NULL,
    provider_id    TEXT,
    expected_usd   NUMERIC     NOT NULL,
    reserved_usd   NUMERIC,
    cost_usd       NUMERIC,
    created_at     TIMESTAMPTZ NOT NULL,
    sent_at        TIMESTAMPTZ,
    ended_at       TIMESTAMPTZ,
    note           TEXT,
    answers        JSONB,
    CONSTRAINT past_day_ai_status_ck CHECK (
        status IN ('WAITING', 'ASKED', 'DONE', 'STOPPED', 'FAILED')),
    CONSTRAINT past_day_ai_sent_ck CHECK (sent_at IS NULL OR reserved_usd IS NOT NULL)
);

-- The same questions are never paid for twice, whatever two clicks do.
CREATE UNIQUE INDEX past_day_ai_once_idx
    ON past_day_ai (user_id, market, day, every_minutes, model, version)
    WHERE status IN ('WAITING', 'ASKED', 'DONE');
CREATE INDEX past_day_ai_sent_idx ON past_day_ai (sent_at);

COMMENT ON TABLE past_day_ai IS
  'Why: the AI''s answers about a past day cost money and come minutes to hours later. One row per '
  'day keeps the answers, survives a restart and counts in the daily AI cap. Apart from real and '
  'paper trades on purpose (ADR-0200).';
COMMENT ON COLUMN past_day_ai.reserved_usd IS
  'The most it can cost, stored before sending; counts in the daily AI cap until cost_usd is known.';
COMMENT ON COLUMN past_day_ai.answers IS
  'The AI''s answers; the trades are worked out from them each time they are shown.';
COMMENT ON COLUMN past_day_ai.note IS 'What it waits for or why it ended, in plain words.';
