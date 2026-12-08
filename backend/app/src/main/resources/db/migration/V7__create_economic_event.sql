-- Phase 2b manual event calendar (ADR-0014, ADR-0022). The user enters high-impact events (central
-- bank decisions, CPI, jobs reports) by hand; an automatic feed replaces the manual entry in
-- Phase 3 behind the same EventCalendar port. The discipline layer blocks new entries from 30
-- minutes before to 30 minutes after a high-impact event, and the checklist score's "event clear"
-- item looks two hours ahead.

CREATE TABLE economic_event (
    id          BIGSERIAL   PRIMARY KEY,
    title       TEXT        NOT NULL,
    event_time  TIMESTAMPTZ NOT NULL,
    impact      TEXT        NOT NULL,
    source      TEXT        NOT NULL DEFAULT 'MANUAL',
    created_by  UUID        REFERENCES app_user (id),
    created_at  TIMESTAMPTZ NOT NULL,
    CONSTRAINT economic_event_impact_ck CHECK (impact IN ('HIGH', 'MEDIUM', 'LOW')),
    CONSTRAINT economic_event_source_ck CHECK (source IN ('MANUAL', 'FEED')),
    CONSTRAINT economic_event_title_ck CHECK (length(title) BETWEEN 1 AND 120)
);

CREATE INDEX economic_event_time_idx ON economic_event (event_time);

COMMENT ON TABLE economic_event IS
  'Why: big scheduled news (rate decisions, CPI, jobs data) moves prices violently and blows '
  'through stops. Events kept here let the discipline layer block new entries around them '
  '(event blackout) and let the checklist score warn when one is close. Entered by hand in '
  'Phase 2; filled by a calendar feed from Phase 3.';
COMMENT ON COLUMN economic_event.impact IS 'Only HIGH events start a blackout; MEDIUM and LOW are shown for context.';
COMMENT ON COLUMN economic_event.source IS 'MANUAL when typed in by a user, FEED from the automatic calendar (Phase 3).';
