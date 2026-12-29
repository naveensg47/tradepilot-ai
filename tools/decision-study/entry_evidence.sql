-- Run with psql -XqAt. The owner is supplied privately via the environment.
\getenv owner TRADEPILOT_TRADING_EXCHANGE_OWNER_ID
BEGIN TRANSACTION ISOLATION LEVEL REPEATABLE READ READ ONLY;
SET LOCAL TIME ZONE 'UTC';
SELECT json_build_object('asof',extract(epoch from transaction_timestamp()));
-- Preserve the first actual gate outcome. A trade must belong to that check and account.
WITH checks AS (
 SELECT DISTINCT ON (decision_id) * FROM pre_trade_check
 WHERE user_id=:'owner'::uuid AND trading_mode='EXCHANGE'
 ORDER BY decision_id,checked_at,id
)
SELECT row_to_json(e) FROM (
 SELECT a.symbol,extract(epoch from a.decided_at) decided,
 extract(epoch from a.candle_open_time) candle,a.timeframe tf,a.ai_latency_ms ms,
 s.trading_style style,coalesce(s.style_timeframe,s.timeframe) hold_frame,
 extract(epoch from r.closed_at) triggered,
 l.waited_ms,l.entry_price look_entry,l.price_after,l.target1_price look_target,
 t.status order_status,ev.acceptance,
 CASE WHEN r.id IS NULL THEN a.close_price ELSE r.trigger_price END reference,
 r.id plan_id, r.id IS NOT NULL plan, s.direction,s.entry_price entry,s.target1_price target,
 s.stop_price stop,s.checklist_score score,p.allowed,
 p.vetoes::jsonb @> '[{"code":"LOW_SCORE"}]' low,
 jsonb_array_length(p.vetoes::jsonb) vetoes,
 extract(epoch from t.opened_at) opened,t.entry_price-t.price_shift fill,
 extract(epoch from t.closed_at) closed,t.pnl/nullif(t.filled_contracts*t.contract_value,0) actual
 FROM checks p JOIN analysis_run a ON a.id=p.decision_id
 JOIN signal s ON s.analysis_run_id=a.id AND s.symbol=a.symbol
 LEFT JOIN ready_trade r ON r.fired_decision_id=a.id AND r.symbol=a.symbol
 LEFT JOIN LATERAL (
   SELECT waited_ms,entry_price,price_after,target1_price FROM second_look
   WHERE ready_trade_id=r.id AND symbol=a.symbol ORDER BY looked_at DESC,id DESC LIMIT 1
 ) l ON true
 LEFT JOIN trade t ON t.pre_trade_check_id=p.id AND t.user_id=p.user_id AND t.venue='TESTNET'
 AND t.decision_id=a.id AND t.symbol=a.symbol
 LEFT JOIN LATERAL (
   SELECT CASE WHEN detail LIKE '%(FILLED)' AND at=t.opened_at THEN 'immediate'
               WHEN detail LIKE '%(OPEN)' THEN 'resting' ELSE 'unknown' END acceptance
   FROM trade_event WHERE trade_id=t.id AND event_type='ACCEPTED' ORDER BY at,id LIMIT 1
 ) ev ON true
 WHERE a.symbol IN ('XAUTUSD','BTCUSD') AND s.adopted_strategy_id IS NULL
 AND s.strategy_candidate IS NULL AND r.re_entry_of_trade IS NULL
 AND (a.ai_latency_ms IS NOT NULL OR r.id IS NOT NULL)
 ORDER BY a.decided_at,a.id
) e;
-- Include untriggered plans so false alerts are measurable.
SELECT json_build_object('watch',id,'symbol',symbol,'trigger',trigger_price,'atr',atr,
 'created',extract(epoch from created_at),'expiry',extract(epoch from expires_at),
 'ended',extract(epoch from closed_at),'fired',fired_decision_id IS NOT NULL)
FROM ready_trade WHERE re_entry_of_trade IS NULL AND symbol IN ('BTCUSD','XAUTUSD');
SELECT json_build_array(symbol,extract(epoch FROM open_time),open,high,low,close)
FROM candle WHERE timeframe='5m' AND symbol IN ('XAUTUSD','BTCUSD')
AND open_time+interval '5 minutes'<=transaction_timestamp() ORDER BY open_time;
ROLLBACK;
