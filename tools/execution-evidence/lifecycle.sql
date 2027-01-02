-- Private pipe to lifecycle.py. Current reconciled TESTNET ledger, by creation time.
\getenv owner TRADEPILOT_TRADING_EXCHANGE_OWNER_ID
BEGIN ISOLATION LEVEL REPEATABLE READ READ ONLY;
SET LOCAL TIME ZONE 'UTC';
SET LOCAL statement_timeout = '45s';
SELECT to_regclass('execution_quote') IS NOT NULL AS has_quotes \gset
\if :{?k_forward}
 SELECT CURRENT_TIMESTAMP < to_timestamp(:cutoff) AS locked \gset
 \if :locked
  DO $$ BEGIN RAISE EXCEPTION 'ADR 0189 settlement window still open'; END $$;
 \endif
\endif
WITH quotes AS (
\if :has_quotes
 SELECT event_id,bid,ask,observed_at,received_at,exchange_at FROM execution_quote
\else
 SELECT NULL::bigint event_id,NULL::numeric bid,NULL::numeric ask,NULL::timestamptz observed_at,
        NULL::timestamptz received_at,NULL::timestamptz exchange_at WHERE false
\endif
)
SELECT row_to_json(snapshot) FROM (
 SELECT t.symbol,t.direction,t.status,t.contracts,t.filled_contracts filled,
\if :{?j_strategy}
        t.risk_amount risk, (t.pnl/nullif(t.risk_amount,0))::text ledger_r,
        extract(epoch FROM p.checked_at) checked, extract(epoch FROM t.updated_at) updated,
        row_number() OVER (ORDER BY t.id) sequence_no,
        s.trading_style style,s.setup_type setup,
        CASE WHEN s.adopted_strategy_id IS NOT NULL THEN
            CASE WHEN ad.id IS NOT NULL AND ad.symbol=t.symbol THEN 'ADOPTED' ELSE 'UNKNOWN' END
          WHEN s.strategy_candidate IS NOT NULL THEN 'UNKNOWN'
          WHEN s.setup_type IN ('RANGE_TRIAL','MULTI_DAY_BREAKOUT','NEWS_FIRST_MOVE','GOLD_NIGHT_RETURN') THEN 'FIXED'
          WHEN s.setup_type IS NULL OR s.setup_type='NONE' THEN 'UNKNOWN'
          WHEN ready.id IS NOT NULL THEN CASE
            WHEN ready.direction=t.direction AND ready.symbol=t.symbol AND src.symbol=t.symbol
              AND src.ai_model IS NOT NULL AND src.ai_judgement IS NOT NULL
              THEN CASE WHEN ready.re_entry_of_trade IS NULL THEN 'PLAN'
                WHEN EXISTS (SELECT 1 FROM trade prior WHERE prior.id=ready.re_entry_of_trade
                  AND prior.user_id=t.user_id AND prior.venue=t.venue AND prior.symbol=t.symbol
                  AND prior.closed_at<=p.checked_at) THEN 'REENTRY'
                ELSE 'UNKNOWN' END
            ELSE 'UNKNOWN' END
          WHEN a.ai_model IS NOT NULL AND a.ai_judgement->>'trade'='true'
             AND a.ai_judgement->>'direction'=t.direction THEN 'AI'
          ELSE 'UNKNOWN' END origin,
        CASE WHEN ad.id IS NOT NULL THEN coalesce(ad.playbook_id,ad.candidate_id) END fingerprint,
\endif
        t.contract_value*t.filled_contracts units,t.planned_entry planned,t.entry_price entry,
        t.entry_price-t.price_shift fill,t.exit_price exit,t.fees,t.pnl,
        extract(epoch FROM a.decided_at) decided,extract(epoch FROM t.created_at) created,
        extract(epoch FROM t.opened_at) opened,extract(epoch FROM t.closed_at) closed,
        extract(epoch FROM t.entry_expires_at) expires,
        t.updated_at >= to_timestamp(:cutoff) OR coalesce(m.updated_at >= to_timestamp(:cutoff),false) later,
        p.allowed IS TRUE AND p.trading_mode='EXCHANGE' authorized,
        t.risk_pct>p.allowed_risk_pct over_risk,
        t.direction=s.direction AND s.symbol=t.symbol aligned_side,
        CASE WHEN t.price_shift IS NOT NULL AND s.entry_price IS NOT NULL
          AND s.stop_price IS NOT NULL AND s.target3_price IS NOT NULL
          THEN t.planned_entry=s.entry_price+t.price_shift AND t.stop_price=s.stop_price+t.price_shift
            AND t.take_profit_price=s.target3_price+t.price_shift END aligned_plan,
        coalesce(t.note LIKE 'Result provisional:%' OR t.note LIKE 'Exit price estimated:%',false) provisional,
        m.trade_id IS NOT NULL managed,m.partial_contracts partial_size,
        m.exit_attempts=1 AND m.exit_reason=t.exit_reason managed_exit,
        count(*) OVER (PARTITION BY t.id) copies,
        coalesce((SELECT json_agg(json_build_object(
          'kind',CASE
            WHEN e.event_type='ACCEPTED' AND e.detail LIKE '%(FILLED)' THEN 'IMMEDIATE'
            WHEN e.event_type='EXIT_SENT' AND e.detail NOT LIKE '% Closing % contracts at market.'
              THEN 'EXIT_OTHER'
            WHEN e.event_type='PARTIAL_EXIT' AND e.detail ~* '^(Target [12]: )?took [1-9][0-9]* of '
              THEN 'REDUCED'
            ELSE e.event_type END,
          'at',extract(epoch FROM e.at),'bid',q.bid,'ask',q.ask,
          'observed',extract(epoch FROM q.observed_at),'received',extract(epoch FROM q.received_at),
          'exchange',extract(epoch FROM q.exchange_at)) ORDER BY e.at,e.id)
          FROM trade_event e LEFT JOIN quotes q ON q.event_id=e.id
          WHERE e.trade_id=t.id AND e.at<to_timestamp(:cutoff)), '[]'::json) events
 FROM trade t
 LEFT JOIN analysis_run a ON a.id=t.decision_id
 LEFT JOIN signal s ON s.analysis_run_id=t.decision_id
\if :{?j_strategy}
 LEFT JOIN ready_trade ready ON ready.fired_decision_id=a.id
 LEFT JOIN analysis_run src ON src.id=ready.source_decision_id
 LEFT JOIN adopted_strategy ad ON ad.id=s.adopted_strategy_id AND ad.user_id=t.user_id
\endif
 LEFT JOIN trade_management m ON m.trade_id=t.id
 LEFT JOIN pre_trade_check p ON p.id=t.pre_trade_check_id AND p.decision_id=t.decision_id AND p.user_id=t.user_id
 WHERE t.user_id=:'owner'::uuid AND t.venue='TESTNET' AND t.symbol IN ('BTCUSD','XAUTUSD')
 AND t.created_at >= to_timestamp(:start)
\if :{?k_forward}
 AND t.created_at < to_timestamp(:creation_end)
\else
 AND t.created_at < to_timestamp(:cutoff)
\endif
 ORDER BY t.created_at,t.id
) snapshot;
\if :{?k_forward}
 -- Sizing uses realized outcomes and funding only.
\else
SELECT json_build_array(symbol,extract(epoch FROM open_time),open,high,low,close)
FROM candle WHERE timeframe='5m' AND symbol IN ('XAUTUSD','BTCUSD')
AND open_time>=to_timestamp(:start) AND open_time<to_timestamp(:cutoff);
\endif
SELECT json_build_array(symbol,extract(epoch FROM open_time),close/100.0)
FROM research_candle WHERE timeframe='1h' AND symbol IN ('FUNDING:XAUTUSD','FUNDING:BTCUSD')
AND source='delta:api.india.delta.exchange' AND open_time>=to_timestamp(:start)-interval '1 day'
AND open_time<to_timestamp(:cutoff);
ROLLBACK;
