-- Weekend pause (ADR-0048): one switch, on by default, that stops new trades on every instrument
-- from Friday evening to Sunday evening New York time. Changed from the Settings page.

CREATE TABLE weekend_pause (
    id          SMALLINT    PRIMARY KEY DEFAULT 1,
    enabled     BOOLEAN     NOT NULL,
    changed_at  TIMESTAMPTZ NOT NULL,
    CONSTRAINT weekend_pause_single_row_ck CHECK (id = 1)
);

COMMENT ON TABLE weekend_pause IS
  'Why: weekend markets are thin and drift, so by default the autopilot takes no new trades on any '
  'instrument at the weekend. The trader can switch this off in Settings; the choice must survive a '
  'restart. One row; no row means the configured default (on).';
COMMENT ON COLUMN weekend_pause.enabled IS 'TRUE: no new trades at the weekend on any instrument.';
