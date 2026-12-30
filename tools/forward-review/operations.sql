-- Private retrospective cohorts, no provider, exchange or free text.
-- EXCHANGE checks have no venue column. All trade measurements are TESTNET only.
\getenv owner TRADEPILOT_TRADING_EXCHANGE_OWNER_ID
BEGIN ISOLATION LEVEL REPEATABLE READ READ ONLY;
SET LOCAL TIME ZONE 'UTC';
SET LOCAL statement_timeout = '30s';
WITH checks AS (
  SELECT a.symbol,p.decision_id,p.allowed,p.checked_at,p.id,
         ARRAY(SELECT x->>'code' FROM jsonb_array_elements(p.vetoes::jsonb) x ORDER BY 1) codes,
         count(*) OVER (PARTITION BY p.decision_id) copies
  FROM pre_trade_check p JOIN analysis_run a ON a.id=p.decision_id
  WHERE p.user_id=:'owner'::uuid AND p.trading_mode='EXCHANGE'
    AND a.symbol IN ('BTCUSD','XAUTUSD')
    AND p.checked_at >= to_timestamp(:start) AND p.checked_at < to_timestamp(:cutoff)
), ordered AS (
  SELECT *,lag(codes) OVER w prior,lag(checked_at) OVER w previous_time
  FROM checks WINDOW w AS (PARTITION BY symbol ORDER BY checked_at,id)
)
SELECT json_build_object('section','checks','symbol',symbol,'allowed',allowed,'codes',codes,
 'checks',count(*),'overlap',count(*) FILTER(WHERE cardinality(codes)>1),
 'repeated_in_check',count(*) FILTER(WHERE cardinality(codes) <>
    (SELECT count(DISTINCT code) FROM unnest(codes) code)),
 'repeated_decision_rows',count(*) FILTER(WHERE copies>1),
 'inconsistent',count(*) FILTER(WHERE allowed IS DISTINCT FROM (cardinality(codes)=0)),
 'consecutive_under_7m',count(*) FILTER(WHERE NOT allowed AND codes=prior
   AND checked_at-previous_time < interval '7 minutes'))
FROM ordered GROUP BY symbol,allowed,codes ORDER BY symbol,allowed,codes;

-- Same planned entry and sign convention as ExecutionQualityCalculator. Never reapply price_shift.
WITH fills AS (
 SELECT t.*, p.allowed_risk_pct, CASE t.direction WHEN 'LONG' THEN 1 WHEN 'SHORT' THEN -1 END d,
        filled_contracts*contract_value units,
        p.allowed IS TRUE AND p.trading_mode='EXCHANGE' authorized,
        t.status='CLOSED' AND t.closed_at < to_timestamp(:cutoff) settled,
        m.trade_id IS NOT NULL managed,m.stop_now,m.target1_hit_at,m.target2_hit_at,
        m.partial_contracts, m.updated_at management_at,
        events.partial_event,events.fill_event,stops.moves,stops.unknown,stops.non_tightening
 FROM trade t
 LEFT JOIN pre_trade_check p ON p.id=t.pre_trade_check_id AND p.user_id=t.user_id
   AND p.decision_id=t.decision_id
 LEFT JOIN trade_management m ON m.trade_id=t.id
 CROSS JOIN LATERAL (
   SELECT count(*)>0 partial_event,
          count(*) FILTER(WHERE v.detail ~* '^(Target [12]: )?took [1-9][0-9]* of ')>0 fill_event
   FROM trade_event v WHERE v.trade_id=t.id AND v.event_type='PARTIAL_EXIT'
     AND v.at < to_timestamp(:cutoff)
 ) events
 CROSS JOIN LATERAL (
   SELECT count(*) moves,count(*) FILTER(WHERE prices IS NULL) unknown,
          count(*) FILTER(WHERE (prices[2]::numeric-prices[1]::numeric)*
              CASE t.direction WHEN 'LONG' THEN 1 WHEN 'SHORT' THEN -1 END <= 0) non_tightening
   FROM (
     SELECT regexp_match(v.detail, ': ([0-9]+[.]?[0-9]*) to ([0-9]+[.]?[0-9]*)[.]$') prices
     FROM trade_event v WHERE v.trade_id=t.id AND v.event_type='STOP_MOVED'
       AND v.at < to_timestamp(:cutoff)
   ) parsed
 ) stops
 WHERE t.user_id=:'owner'::uuid AND t.venue='TESTNET' AND t.symbol IN ('BTCUSD','XAUTUSD')
   AND t.opened_at >= to_timestamp(:start) AND t.opened_at < to_timestamp(:cutoff)
), measured AS (
 SELECT *,d*(entry_price-planned_entry) slip,fees/nullif(units,0) fee_points,
        d*(exit_price-entry_price)*units gross,
        d*(stop_now-stop_price) stop_change,
        managed AND management_at < to_timestamp(:cutoff) observable
 FROM fills
)
SELECT json_build_object('section','fills','symbol',symbol,'opened',count(*),
 'unverified_approval',count(*) FILTER(WHERE NOT authorized),
 'risk_comparable',count(risk_pct-allowed_risk_pct),
 'risk_over_approval',count(*) FILTER(WHERE risk_pct>allowed_risk_pct),
 'entry_slip_n',count(slip),'mean_entry_slip_points',round(avg(slip),5),
 'mean_adverse_only_points',round(avg(slip) FILTER(WHERE slip>0),5),
 'adverse_entries',count(*) FILTER(WHERE slip>0),
 'mean_entry_slip_r',round(avg(slip/nullif(abs(planned_entry-stop_price),0)),5),
 'spread_status','no contemporaneous bid/ask pair',
 'closed',count(*) FILTER(WHERE settled),
 'fees_n',count(fee_points) FILTER(WHERE settled),
 'mean_fee_points',round(avg(fee_points) FILTER(WHERE settled),5),
 'fee_erased_gain',count(*) FILTER(WHERE settled AND gross>0 AND pnl<=0 AND fees>=gross),
 'accounting_known',count(gross-fees-pnl) FILTER(WHERE settled),
 'unreconciled',count(*) FILTER(WHERE settled AND abs(gross-fees-pnl)>0.0001),
 'management_n',count(*) FILTER(WHERE observable),
 'missing_management',count(*) FILTER(WHERE NOT managed),
 'stop_moves',sum(moves),'unparsed_moves',sum(unknown),'non_tightening_moves',sum(non_tightening),
 'stop_behind_initial',count(*) FILTER(WHERE observable AND stop_change<0),
 'target_order_errors',count(*) FILTER(WHERE observable AND target2_hit_at IS NOT NULL
     AND (target1_hit_at IS NULL OR target2_hit_at<target1_hit_at)),
 'partial_size_errors',count(*) FILTER(WHERE observable AND
     (partial_contracts<0 OR partial_contracts>filled_contracts)),
 'target_or_refusal_only',count(*) FILTER(WHERE observable AND partial_event
     AND NOT fill_event AND partial_contracts=0),
 'partial_fill_n',count(*) FILTER(WHERE observable AND partial_contracts>0),
 'fill_note_disagreement',count(*) FILTER(WHERE observable AND
     (partial_contracts>0) IS DISTINCT FROM fill_event))
FROM measured GROUP BY symbol ORDER BY symbol;
ROLLBACK;
