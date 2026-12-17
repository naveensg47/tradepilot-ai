-- Learning proposals (R17): the trader's own, private, versioned ideas for what to change, each
-- tied to the replay evidence it came from (instrument, day, the moment it was seen as of, plans).
-- Nothing in the app reads them to trade or to prompt the AI: accepting one only records the
-- decision; the trader makes the change by hand (no automatic adoption).

CREATE TABLE learning_proposal (
    id                 BIGSERIAL   PRIMARY KEY,
    user_id            UUID        NOT NULL REFERENCES app_user (id),
    proposal_key       UUID        NOT NULL,
    version            INTEGER     NOT NULL,
    title              TEXT        NOT NULL,
    change_text        TEXT        NOT NULL,
    reason             TEXT        NOT NULL,
    evidence_symbol    TEXT,
    evidence_day       DATE,
    evidence_as_of     TIMESTAMPTZ,
    evidence_plan_ids  BIGINT[]    NOT NULL DEFAULT '{}',
    status             TEXT        NOT NULL,
    created_at         TIMESTAMPTZ NOT NULL,
    decided_at         TIMESTAMPTZ,
    CONSTRAINT learning_proposal_version_uq UNIQUE (proposal_key, version),
    CONSTRAINT learning_proposal_version_ck CHECK (version >= 1),
    CONSTRAINT learning_proposal_status_ck
        CHECK (status IN ('PROPOSED', 'ACCEPTED', 'REJECTED', 'WITHDRAWN', 'SUPERSEDED'))
);

CREATE INDEX learning_proposal_user_idx ON learning_proposal (user_id, created_at DESC);

-- A version's words and evidence never change and no row is deleted; only its status (and when
-- it was decided) may move on.
CREATE FUNCTION learning_proposal_guard() RETURNS trigger AS $$
BEGIN
    IF TG_OP = 'DELETE' THEN
        RAISE EXCEPTION 'learning_proposal rows are kept';
    END IF;
    IF NEW.user_id IS DISTINCT FROM OLD.user_id
       OR NEW.proposal_key IS DISTINCT FROM OLD.proposal_key
       OR NEW.version IS DISTINCT FROM OLD.version
       OR NEW.title IS DISTINCT FROM OLD.title
       OR NEW.change_text IS DISTINCT FROM OLD.change_text
       OR NEW.reason IS DISTINCT FROM OLD.reason
       OR NEW.evidence_symbol IS DISTINCT FROM OLD.evidence_symbol
       OR NEW.evidence_day IS DISTINCT FROM OLD.evidence_day
       OR NEW.evidence_as_of IS DISTINCT FROM OLD.evidence_as_of
       OR NEW.evidence_plan_ids IS DISTINCT FROM OLD.evidence_plan_ids
       OR NEW.created_at IS DISTINCT FROM OLD.created_at THEN
        RAISE EXCEPTION 'a learning_proposal version cannot be edited; add a new version';
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER learning_proposal_guard
    BEFORE UPDATE OR DELETE ON learning_proposal
    FOR EACH ROW EXECUTE FUNCTION learning_proposal_guard();

COMMENT ON TABLE learning_proposal IS
  'Why: replaying a day often shows something the trader would change. This keeps each idea as '
  'a private, versioned proposal with the replay evidence it came from, and the trader''s decision '
  'on it (R17). Nothing in the app applies an accepted proposal: the trader makes the change by '
  'hand. A version''s words cannot be edited; a revision is a new version.';
COMMENT ON COLUMN learning_proposal.proposal_key IS
  'Same for every version of one proposal; version counts from 1.';
COMMENT ON COLUMN learning_proposal.status IS
  'PROPOSED, then ACCEPTED, REJECTED or WITHDRAWN by the trader; SUPERSEDED when a newer version '
  'was added.';
COMMENT ON COLUMN learning_proposal.evidence_as_of IS
  'The replay moment the idea was seen at (as-of mode shows nothing after it); NULL when none.';
