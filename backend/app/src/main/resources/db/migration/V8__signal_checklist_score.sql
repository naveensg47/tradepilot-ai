-- Phase 2b pre-trade checklist score (ADR-0020). Every signal gets a 0-100 score from nine
-- weighted code checks; the discipline layer's minimum-score rule reads it, and the weekly what-if
-- report (Phase 3) replays signals by score.

ALTER TABLE signal
    ADD COLUMN checklist_score SMALLINT,
    ADD COLUMN checklist       JSONB,
    ADD CONSTRAINT signal_checklist_score_ck CHECK (
        checklist_score IS NULL OR checklist_score BETWEEN 0 AND 100);

COMMENT ON COLUMN signal.checklist_score IS
  'Pre-trade checklist score 0-100: weight passed / weight applicable x 100 (ADR-0020). NULL for '
  'signals made before Phase 2b.';
COMMENT ON COLUMN signal.checklist IS
  'Checklist items as JSON: item, PASS/PARTIAL/FAIL/NA and a plain-language detail.';
