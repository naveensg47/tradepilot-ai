-- ADR-0125 (Naveen, 2026-12-22): "Ask the AI" on the chart. Questions, answers and what each cost.

CREATE TABLE chart_question (
    id                BIGSERIAL   PRIMARY KEY,
    user_id           UUID        NOT NULL REFERENCES app_user (id) ON DELETE CASCADE,
    symbol            TEXT        NOT NULL,
    asked_at          TIMESTAMPTZ NOT NULL,
    price             NUMERIC,
    question          TEXT        NOT NULL,
    answer            TEXT,
    changes_mind      TEXT,
    prompt_version    TEXT        NOT NULL,
    ai_model          TEXT        NOT NULL,
    ai_input_tokens   BIGINT      NOT NULL,
    ai_output_tokens  BIGINT      NOT NULL,
    cost_usd          NUMERIC     NOT NULL,
    CONSTRAINT chart_question_len_ck CHECK (char_length(question) BETWEEN 1 AND 300),
    CONSTRAINT chart_question_cost_ck CHECK (cost_usd >= 0)
);

CREATE INDEX chart_question_user_symbol_idx ON chart_question (user_id, symbol, asked_at DESC);
CREATE INDEX chart_question_asked_idx ON chart_question (asked_at);

COMMENT ON TABLE chart_question IS
  'Why: the trader can question the AI''s plan on the chart. One row per question the AI was billed '
  'for: the last ones are shown again and sent along so a follow-up makes sense, and their cost '
  'counts in the questions'' daily allowance and the daily AI cap, also after a restart.';
COMMENT ON COLUMN chart_question.price IS 'The market''s price when asked; NULL when unknown.';
COMMENT ON COLUMN chart_question.answer IS
  'What the AI answered; NULL when the call was billed but gave no usable answer.';
COMMENT ON COLUMN chart_question.changes_mind IS
  'The price or event that would change the AI''s view; NULL when it does not apply.';
COMMENT ON COLUMN chart_question.cost_usd IS 'Cost of the call at the prices set that day.';
