-- One consistent owner/TESTNET snapshot. No credentials, account IDs, event text or AI text output.
\getenv owner TRADEPILOT_TRADING_EXCHANGE_OWNER_ID
BEGIN TRANSACTION ISOLATION LEVEL REPEATABLE READ READ ONLY;
SET LOCAL TIME ZONE 'UTC';
\if :{?f_final}
DO $$ BEGIN
 IF transaction_timestamp() < timestamptz '2027-05-10 00:00+00' THEN
   RAISE EXCEPTION 'HOLD until 10 May 2027 UTC';
 END IF;
END $$;
\set opens '2027-01-04'
\set until '2027-05-03'
\set cutoff '2027-05-10'
\else
\set opens '2026-12-11'
\set until '2026-12-30'
\set cutoff '2026-12-30'
\endif
SELECT row_to_json(e) FROM (
 SELECT t.symbol, s.setup_type AS setup, t.direction, t.status, t.exit_reason AS reason,
 extract(epoch FROM t.created_at) AS created, extract(epoch FROM t.opened_at) AS opened,
 extract(epoch FROM t.closed_at) AS closed, t.entry_price AS venue_entry,
 t.entry_price-t.price_shift AS fill,t.exit_price AS venue_exit,
 t.filled_contracts*t.contract_value AS units,t.fees,t.pnl,
 p.allowed IS TRUE AND p.trading_mode='EXCHANGE' AS allowed,
 s.direction=t.direction AND s.symbol=t.symbol AND a.symbol=t.symbol AS matched,
 s.setup_type IN ('RANGE_TRIAL','MULTI_DAY_BREAKOUT','NEWS_FIRST_MOVE','GOLD_NIGHT_RETURN') OR s.adopted_strategy_id IS NOT NULL OR s.strategy_candidate IS NOT NULL AS strategy,
 a.ai_model IS NOT NULL AND a.ai_judgement->>'trade'='true' AND a.ai_judgement->>'direction'=t.direction AS affirmative,
 r.id IS NOT NULL AS plan,r.re_entry_of_trade IS NOT NULL AS retry,
 r.direction=t.direction AND r.symbol=t.symbol AND src.symbol=t.symbol
   AND src.ai_model IS NOT NULL AND src.ai_judgement IS NOT NULL AS plan_origin,
 CASE WHEN r.id IS NULL THEN a.ai_judgement->'conviction' ELSE to_jsonb(r.conviction) END AS conviction,
 CASE WHEN r.id IS NULL THEN a.price_action ELSE src.price_action END->>'structure' AS local_side,
 CASE WHEN r.id IS NULL THEN a.price_action ELSE src.price_action END->>'higherStructure' AS higher_side,
 extract(epoch FROM CASE WHEN r.id IS NULL THEN a.decided_at ELSE r.created_at END) AS thesis,
 extract(epoch FROM a.decided_at) AS decided, extract(epoch FROM a.candle_open_time) AS candle,
 a.timeframe AS frame, coalesce(s.style_timeframe,s.timeframe) AS hold_frame,
 coalesce(s.trading_style,'legacy') AS style,s.entry_price AS entry,s.stop_price AS stop,s.target1_price AS target,
 CASE WHEN r.id IS NULL THEN s.stop_price ELSE r.stop_price END AS thesis_stop,
 m.trade_id IS NOT NULL AS managed, m.partial_contracts AS partial_size,
 extract(epoch FROM m.target1_hit_at) AS target_at,
 (SELECT extract(epoch FROM min(v.at)) FROM trade_event v
  WHERE v.trade_id=t.id AND v.event_type='PARTIAL_EXIT') AS partial_at,
 m.target1_hit_at IS NOT NULL AND m.target1_hit_at <= t.closed_at AS target_hit,
 EXISTS (SELECT FROM trade_event v WHERE v.trade_id=t.id AND v.event_type='PARTIAL_EXIT') AS partial_event,
 EXISTS (SELECT FROM trade_event v WHERE v.trade_id=t.id AND v.event_type='ACCEPTED'
         AND v.at=t.opened_at AND v.detail LIKE '%(FILLED)') AS immediate,
 count(*) OVER (PARTITION BY t.id) AS copies
 FROM trade t
 LEFT JOIN pre_trade_check p ON p.id=t.pre_trade_check_id AND p.user_id=t.user_id AND p.decision_id=t.decision_id
 LEFT JOIN analysis_run a ON a.id=t.decision_id
 LEFT JOIN signal s ON s.analysis_run_id=a.id
 LEFT JOIN ready_trade r ON r.fired_decision_id=a.id
 LEFT JOIN analysis_run src ON src.id=r.source_decision_id
 LEFT JOIN trade_management m ON m.trade_id=t.id
 WHERE t.user_id=:'owner'::uuid AND t.venue='TESTNET' AND t.symbol IN ('BTCUSD','XAUTUSD')
 AND t.opened_at >= :'opens' AND t.opened_at < :'until'
 ORDER BY t.opened_at,t.id
) e;
SELECT json_build_array(symbol,extract(epoch FROM open_time),open,high,low,close)
FROM candle WHERE timeframe='5m' AND symbol IN ('XAUTUSD','BTCUSD')
AND open_time >= :'opens'::date - 52 AND open_time < :'cutoff' ORDER BY open_time;
SELECT json_build_array(symbol,extract(epoch FROM open_time),close/100.0)
FROM research_candle WHERE timeframe='1h' AND symbol IN ('FUNDING:XAUTUSD','FUNDING:BTCUSD')
AND source='delta:api.india.delta.exchange' AND open_time >= :'opens'::date - 1
AND open_time < :'cutoff' ORDER BY open_time;
ROLLBACK;
