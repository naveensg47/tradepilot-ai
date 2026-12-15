-- Sizing by setup quality (ADR-0064): each allowed check records the grade its size came from,
-- so the Autopilot and Trades pages can say "A+ setup, full size" or "Weaker setup, half size".
ALTER TABLE pre_trade_check ADD COLUMN setup_grade TEXT;

ALTER TABLE pre_trade_check ADD CONSTRAINT pre_trade_check_setup_grade_ck
    CHECK (setup_grade IS NULL OR setup_grade IN ('A_PLUS', 'STANDARD'));

COMMENT ON COLUMN pre_trade_check.setup_grade IS
  'Setup grade the risk was sized by (ADR-0064): A_PLUS = full per-trade risk, STANDARD = a share '
  'of it (half by default). NULL for checks made before V35.';
