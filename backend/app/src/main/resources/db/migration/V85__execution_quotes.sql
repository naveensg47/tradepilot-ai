-- ADR 0187. No backfill. Trade ownership and venue follow the parent event.
CREATE TABLE execution_quote (
    event_id BIGINT PRIMARY KEY REFERENCES trade_event(id) ON DELETE CASCADE,
    observed_at TIMESTAMPTZ NOT NULL,
    received_at TIMESTAMPTZ NOT NULL,
    exchange_at TIMESTAMPTZ NOT NULL,
    source TEXT NOT NULL CHECK (source IN ('TICKER','BOOK')),
    bid NUMERIC NOT NULL CHECK (bid > 0),
    ask NUMERIC NOT NULL CHECK (ask >= bid),
    CHECK (exchange_at <= received_at AND received_at <= observed_at)
);
COMMENT ON TABLE execution_quote IS
 'Why: retain contemporaneous same-venue quotes at local trade observations for private execution audits. Missing rows are unknown.';
REVOKE ALL ON execution_quote FROM PUBLIC;
