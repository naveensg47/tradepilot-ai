-- ADR-0195: suggested trades on Nifty 50 and Sensex, followed on paper.
CREATE TABLE index_suggestion (
    id            BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    market        TEXT          NOT NULL,
    signal_day    DATE          NOT NULL,
    side          TEXT          NOT NULL,
    state         TEXT          NOT NULL,
    stop_points   NUMERIC(14,2) NOT NULL,
    target_points NUMERIC(14,2) NOT NULL,
    lot_size      INTEGER       NOT NULL,
    entry_day     DATE,
    entry         NUMERIC(14,2),
    exit_day      DATE,
    exit          NUMERIC(14,2),
    cost_points   NUMERIC(14,2),
    created_at    TIMESTAMPTZ   NOT NULL,
    CONSTRAINT index_suggestion_day_uq UNIQUE (market, signal_day),
    CONSTRAINT index_suggestion_side_ck CHECK (side IN ('BUY', 'SELL')),
    CONSTRAINT index_suggestion_state_ck CHECK (state IN ('WAITING', 'RUNNING', 'TARGET', 'STOPPED')),
    CONSTRAINT index_suggestion_entry_ck CHECK ((state = 'WAITING') = (entry IS NULL)),
    CONSTRAINT index_suggestion_exit_ck CHECK ((state IN ('TARGET', 'STOPPED')) = (exit IS NOT NULL))
);

-- At most one suggestion per index that has not ended.
CREATE UNIQUE INDEX index_suggestion_live_uq ON index_suggestion (market)
    WHERE state IN ('WAITING', 'RUNNING');

COMMENT ON TABLE index_suggestion IS
  'Why: a suggestion is stored before the market opens and its result when it ends, so the record '
  'cannot look better afterwards than it was. Kept apart from the trade tables on purpose: nothing '
  'here is an order, and nothing that sizes, limits or judges the autopilot may read it.';
COMMENT ON COLUMN index_suggestion.cost_points IS
  'Estimated charges, slippage and futures premium in index points.';
