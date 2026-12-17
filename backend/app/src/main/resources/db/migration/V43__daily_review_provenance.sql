-- IR-02 (2026-12-16): whose private inputs taught each nightly review. Since ADR-0071 the review
-- reads only the exchange owner's thumbs, journal notes and what-if patterns. If the owner is ever
-- replaced, the old owner's lessons and morning report must not steer or be shown to the new one.
-- Rows written before this migration cannot say whose inputs they used, so they are marked as
-- having owner inputs with no known owner: they stay stored for the audit but are no longer fed
-- to the AI or shown. The next nightly review (06:30 IST) writes a stamped one. Nothing is deleted.

ALTER TABLE daily_review
    ADD COLUMN owner_inputs boolean NOT NULL DEFAULT TRUE,
    ADD COLUMN inputs_from uuid NULL REFERENCES app_user (id) ON DELETE SET NULL,
    ADD CONSTRAINT daily_review_inputs_from_ck CHECK (owner_inputs OR inputs_from IS NULL);

COMMENT ON COLUMN daily_review.owner_inputs IS
  'TRUE when the exchange owner''s private inputs (thumbs, journal, what-if patterns) taught this '
  'review, or when unknown (rows before V43). FALSE when it used calls and outcomes only.';
COMMENT ON COLUMN daily_review.inputs_from IS
  'The account whose private inputs taught this review; NULL when none or unknown. Only that '
  'account, while it is the exchange owner, sees the review or has its lessons fed to the AI (IR-02).';
