-- ADR 0191. Private pipe only. No raw text, account IDs or P&L.
\getenv owner TRADEPILOT_TRADING_EXCHANGE_OWNER_ID
BEGIN ISOLATION LEVEL REPEATABLE READ READ ONLY;
SET LOCAL TIME ZONE 'UTC';
SET LOCAL statement_timeout='45s';
\set first '2026-12-11'
\set cutoff '2026-12-30'
SELECT json_build_object('symbol',a.symbol,'proposing_reads',count(*),
 'armed_reads',count(*) FILTER (WHERE EXISTS (
 SELECT FROM ready_trade r WHERE r.source_decision_id=a.id AND r.symbol=a.symbol
 AND r.re_entry_of_trade IS NULL AND r.created_at>=a.decided_at AND r.created_at<:'cutoff')))
FROM analysis_run a
WHERE a.symbol IN ('BTCUSD','XAUTUSD') AND a.ai_model IS NOT NULL
 AND a.decided_at>=:'first' AND a.decided_at<:'cutoff'
 AND CASE WHEN jsonb_typeof(a.ai_judgement->'readyTrades')='array'
          THEN jsonb_array_length(a.ai_judgement->'readyTrades')>0 ELSE false END
 AND NOT EXISTS (SELECT FROM ready_trade x WHERE x.fired_decision_id=a.id)
GROUP BY a.symbol;

SELECT row_to_json(plan) FROM (
 SELECT r.symbol,r.direction,r.status,r.trigger_price AS trigger,r.price_at_arming AS armed,
 r.atr,r.stop_price AS stop,r.target1_price AS target,
 extract(epoch FROM r.created_at) AS created,extract(epoch FROM r.expires_at) AS expiry,
 extract(epoch FROM r.closed_at) AS closed,
 r.re_entry_of_trade IS NOT NULL AS retry,
 src.symbol=r.symbol AND src.ai_model IS NOT NULL AND src.ai_judgement IS NOT NULL
 AND src.decided_at<=r.created_at AND NOT EXISTS
 (SELECT FROM ready_trade x WHERE x.fired_decision_id=src.id) AS verified,
 CASE WHEN r.closed_detail='Its time ran out before the trigger' THEN 'timeout'
      WHEN r.closed_detail LIKE 'The price jumped to %not chasing%' THEN 'jump'
      WHEN r.closed_detail='Cancelled by the AI''s newer read' THEN 'cancelled'
      WHEN r.closed_detail='A newer read replaced it' THEN 'legacy'
      WHEN r.closed_detail='A newer read moved it' THEN 'moved'
      WHEN r.closed_detail LIKE 'The newer read is on the % side%' THEN 'opposite'
      WHEN r.closed_detail LIKE 'The trade map holds four%' THEN 'capacity'
      ELSE 'unknown' END AS detail,
 count(*) OVER (PARTITION BY r.id) AS copies,
 EXISTS (SELECT FROM ready_trade x WHERE x.fired_decision_id=r.fired_decision_id
         AND x.id<>r.id AND x.created_at<:'cutoff') AS shared,
 l.verdict,l.waited_ms,extract(epoch FROM l.looked_at) AS reviewed,
 l.symbol=r.symbol AND l.direction=r.direction AS review_ok,
 a.outcome,a.skip_reason AS gate,a.symbol=r.symbol AS decision_ok,
 extract(epoch FROM a.decided_at) AS decided,
 CASE WHEN NOT p.allowed THEN (SELECT string_agg(DISTINCT v->>'code', ',' ORDER BY v->>'code')
    FROM jsonb_array_elements(p.vetoes) v WHERE v->>'code' ~ '^[A-Z0-9_]+$') END AS veto,
 p.allowed,p.trading_mode AS mode,extract(epoch FROM p.checked_at) AS checked,
 t.symbol=r.symbol AND t.direction=r.direction AND t.decision_id=r.fired_decision_id AS trade_ok,
 extract(epoch FROM t.created_at) AS ordered,extract(epoch FROM t.opened_at) AS opened,
 t.updated_at>=:'cutoff' AS later,t.filled_contracts AS filled,t.contracts,
 t.entry_price-t.price_shift AS fill
 FROM ready_trade r
 LEFT JOIN analysis_run src ON src.id=r.source_decision_id
 LEFT JOIN analysis_run a ON a.id=r.fired_decision_id AND a.decided_at<:'cutoff'
 LEFT JOIN second_look l ON l.ready_trade_id=r.id AND l.looked_at<:'cutoff'
 LEFT JOIN pre_trade_check p ON p.decision_id=a.id AND p.user_id=:'owner'::uuid AND p.checked_at<:'cutoff'
 LEFT JOIN trade t ON t.pre_trade_check_id=p.id AND t.user_id=p.user_id
   AND t.venue='TESTNET' AND t.created_at<:'cutoff'
 WHERE r.symbol IN ('BTCUSD','XAUTUSD') AND r.created_at>=:'first' AND r.created_at<:'cutoff'
) plan;
SELECT json_build_array(symbol,extract(epoch FROM open_time),low,high)
FROM research_candle WHERE symbol IN ('BTCUSD','XAUTUSD') AND timeframe='1m'
 AND source='delta:api.india.delta.exchange' AND open_time>=:'first' AND open_time<:'cutoff';
ROLLBACK;
