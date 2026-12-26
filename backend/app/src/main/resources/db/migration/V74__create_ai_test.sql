-- ADR-0137: test on past markets whether the AI's read predicts better than chance, and which
-- version of its instructions predicts best.

CREATE TABLE ai_test (
    id             BIGSERIAL   PRIMARY KEY,
    user_id        UUID        NOT NULL REFERENCES app_user (id),
    status         TEXT        NOT NULL,
    request        JSONB       NOT NULL,
    model          TEXT        NOT NULL,
    note           TEXT,
    estimated_usd  NUMERIC     NOT NULL,
    max_usd        NUMERIC     NOT NULL,
    started_at     TIMESTAMPTZ NOT NULL,
    finished_at    TIMESTAMPTZ,
    CONSTRAINT ai_test_status_ck CHECK (
        status IN ('PREPARING', 'RUNNING', 'DONE', 'STOPPED', 'FAILED'))
);

-- One test at a time, whatever two clicks or two app instances do.
CREATE UNIQUE INDEX ai_test_one_active_idx ON ai_test ((true))
    WHERE status IN ('PREPARING', 'RUNNING');
CREATE INDEX ai_test_user_idx ON ai_test (user_id, id DESC);

COMMENT ON TABLE ai_test IS
  'Why: the user starts a test that takes hours to days. One row per test keeps what is asked, what '
  'it may cost and where it stands, so a restart carries on (ADR-0137).';
COMMENT ON COLUMN ai_test.note IS 'What it is doing, waiting for or ended with, in plain words.';
COMMENT ON COLUMN ai_test.estimated_usd IS 'Expected cost shown before the start.';
COMMENT ON COLUMN ai_test.max_usd IS 'The test ends rather than cost more than this.';

CREATE TABLE ai_test_batch (
    id            BIGSERIAL   PRIMARY KEY,
    test_id       BIGINT      NOT NULL REFERENCES ai_test (id),
    provider_id   TEXT,
    sent_at       TIMESTAMPTZ NOT NULL,
    questions     INTEGER     NOT NULL,
    reserved_usd  NUMERIC     NOT NULL,
    cost_usd      NUMERIC,
    ended_at      TIMESTAMPTZ
);

CREATE INDEX ai_test_batch_sent_idx ON ai_test_batch (sent_at);
CREATE INDEX ai_test_batch_test_idx ON ai_test_batch (test_id);

COMMENT ON TABLE ai_test_batch IS
  'Why: questions are sent in groups and answered later at half price. The row is written before '
  'sending, so the group counts in the daily AI cap at the most it can cost until the real cost is '
  'known, also after a restart (ADR-0137).';
COMMENT ON COLUMN ai_test_batch.provider_id IS
  'The AI service''s id of the group; NULL when sending did not finish.';
COMMENT ON COLUMN ai_test_batch.reserved_usd IS 'The most the group can cost.';
COMMENT ON COLUMN ai_test_batch.cost_usd IS 'What it really cost; NULL until the answers are in.';

CREATE TABLE ai_test_answer (
    id            BIGSERIAL   PRIMARY KEY,
    test_id       BIGINT      NOT NULL REFERENCES ai_test (id),
    batch_id      BIGINT      REFERENCES ai_test_batch (id),
    symbol        TEXT        NOT NULL,
    asked_moment  TIMESTAMPTZ NOT NULL,
    version       TEXT        NOT NULL,
    status        TEXT        NOT NULL,
    judgement     JSONB,
    score         JSONB,
    problem       TEXT,
    CONSTRAINT ai_test_answer_uk UNIQUE (test_id, symbol, asked_moment, version),
    CONSTRAINT ai_test_answer_status_ck CHECK (
        status IN ('WAITING', 'ASKED', 'ANSWERED', 'FAILED')),
    CONSTRAINT ai_test_answer_scored_ck CHECK (
        status <> 'ANSWERED' OR (judgement IS NOT NULL AND score IS NOT NULL))
);

CREATE INDEX ai_test_answer_batch_idx ON ai_test_answer (batch_id);
CREATE INDEX ai_test_answer_moment_idx ON ai_test_answer (symbol, asked_moment);

COMMENT ON TABLE ai_test_answer IS
  'Why: one row per past moment and version of the instructions, with the AI''s answer and what '
  'became of it, compared with random entries. Rows of all tests add up to one score, and new tests '
  'draw other moments (ADR-0137).';
COMMENT ON COLUMN ai_test_answer.asked_moment IS 'The past candle close the AI was asked about.';
COMMENT ON COLUMN ai_test_answer.version IS
  'Tag of the instructions; new wording gets a new tag, so scores never mix.';
