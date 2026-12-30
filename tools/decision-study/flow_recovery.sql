-- ADR 0192. No account, trade, prompt, outcome ledger or free-text fields.
BEGIN ISOLATION LEVEL REPEATABLE READ READ ONLY;
SET LOCAL TIME ZONE 'UTC';
SET LOCAL statement_timeout='45s';
\set first '2026-12-11'
\set cutoff '2026-12-30'
SELECT row_to_json(q) FROM (
 SELECT r.symbol,r.direction,r.trigger_price AS trigger,r.price_at_arming AS armed,
 r.atr,r.stop_price AS stop,r.target1_price AS target,
 extract(epoch FROM r.created_at) AS created,extract(epoch FROM r.expires_at) AS expiry,
 extract(epoch FROM r.closed_at) AS claimed,extract(epoch FROM a.decided_at) AS decided,
 a.outcome,a.skip_reason AS gate,extract(epoch FROM l.looked_at) AS reviewed,l.waited_ms,
 l.symbol=r.symbol AND l.direction=r.direction AS review_ok,
 count(*) OVER (PARTITION BY r.id) AS copies
 FROM ready_trade r
 JOIN analysis_run src ON src.id=r.source_decision_id AND src.symbol=r.symbol
 JOIN analysis_run a ON a.id=r.fired_decision_id AND a.symbol=r.symbol
 LEFT JOIN second_look l ON l.ready_trade_id=r.id
 WHERE r.symbol IN ('BTCUSD','XAUTUSD') AND r.status='FIRED' AND r.re_entry_of_trade IS NULL
 AND r.created_at>=:'first' AND r.created_at<:'cutoff' AND a.decided_at<:'cutoff'
 AND src.ai_model IS NOT NULL AND src.ai_judgement IS NOT NULL AND src.decided_at<=r.created_at
 AND NOT EXISTS (SELECT FROM ready_trade x WHERE x.fired_decision_id=src.id)
 AND NOT EXISTS (SELECT FROM ready_trade x WHERE x.fired_decision_id=r.fired_decision_id
                 AND x.id<>r.id AND x.created_at<:'cutoff')
 ORDER BY r.id
) q;
SELECT json_build_array(symbol,extract(epoch FROM open_time),open,high,low,close)
FROM research_candle WHERE symbol IN ('BTCUSD','XAUTUSD') AND timeframe='5m'
 AND source='delta:api.india.delta.exchange' AND open_time>=:'first' AND open_time<:'cutoff';
SELECT json_build_array(symbol,extract(epoch FROM open_time),close/100.0)
FROM research_candle WHERE symbol IN ('FUNDING:BTCUSD','FUNDING:XAUTUSD') AND timeframe='1h'
 AND source='delta:api.india.delta.exchange' AND open_time>=:'first'::timestamptz-interval '1 day'
 AND open_time<:'cutoff';
ROLLBACK;
