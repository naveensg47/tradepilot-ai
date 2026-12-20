-- ADR 0102. Shared market observations only. No account decisions or free text.
CREATE TABLE forward_evidence (
 symbol text NOT NULL,
 entry_at timestamptz NOT NULL,
 captured_at timestamptz NOT NULL DEFAULT clock_timestamp(),
 decision_id bigint,
 snapshot jsonb NOT NULL,
 outcome jsonb,
 resolved_at timestamptz,
 PRIMARY KEY(symbol,entry_at),
 CHECK (captured_at < entry_at AND captured_at >= entry_at - interval '5 minutes'),
 CHECK ((resolved_at IS NULL) = (outcome IS NULL)),
 CHECK (resolved_at IS NULL OR resolved_at >= entry_at + interval '1 hour')
);
CREATE INDEX forward_pending ON forward_evidence(entry_at) WHERE outcome IS NULL;
COMMENT ON TABLE forward_evidence IS 'Why: Preserve predictions before entry for prospective comparisons without hindsight or execution effects.';
