-- Run read-only on the application candle feed. No research or exchange fills.
WITH params AS (
 SELECT :'since'::timestamptz lo, :'until'::timestamptz hi,
        :'account'::uuid owner_id, :'symbol'::text symbol, :'cost'::numeric cost
), trades AS (
 SELECT s.id,s.closed_at,s.result_r,s.entry_price entry,s.risk_per_unit risk,
        s.stop_price stop,s.target1_price target,s.symbol,p.cost,p.hi,
        CASE s.direction WHEN 'LONG' THEN 1 WHEN 'SHORT' THEN -1 END side,
        date_bin('5 minutes',s.activated_at,timestamptz '2000-01-01 UTC') started,
        s.activated_at
 FROM signal s JOIN params p ON p.symbol=s.symbol
 WHERE s.activated_at>=p.lo AND s.activated_at<p.hi
 AND p.cost>=0 AND p.cost<'Infinity'::numeric
 AND EXISTS (SELECT FROM pre_trade_check c WHERE c.decision_id=s.analysis_run_id
   AND c.user_id=p.owner_id AND c.allowed AND c.trading_mode='PAPER'
   AND c.checked_at<=s.activated_at)
), observed AS (
 SELECT t.*,b.*,started+interval '15 minutes' proposed
 FROM trades t CROSS JOIN LATERAL (
  SELECT count(*) n,
   max(c.close) FILTER (WHERE i=1) first_close,
   max(c.close) FILTER (WHERE i=2) second_close,
   max(c.open) FILTER (WHERE i=3) exit_open,
   min(c.low) FILTER (WHERE i<3) trough,max(c.high) FILTER (WHERE i<3) peak
  FROM generate_series(0,3) g(i)
  JOIN candle c ON c.symbol=t.symbol AND c.timeframe='5m'
   AND c.open_time=t.started+i*interval '5 minutes' AND c.open_time<t.hi
   AND c.open_time<t.closed_at
 ) b
), decisions AS (
 SELECT *,CASE
  WHEN closed_at IS NULL OR closed_at>=hi THEN 'pending'
  WHEN closed_at<activated_at OR result_r IS NULL OR side IS NULL OR risk<=0
    OR (entry-stop)*side<=0 OR (target-entry)*side<=0 THEN 'invalid'
  WHEN closed_at<=proposed THEN 'already_closed'
  WHEN n<>4 THEN 'missing'
  WHEN least(trough,exit_open)<=least(stop,target)
    OR greatest(peak,exit_open)>=greatest(stop,target) THEN 'boundary'
  WHEN (first_close-entry)*side<0 AND (second_close-first_close)*side<0
    AND (second_close-entry)*side<=-risk/2 THEN 'exit'
  ELSE 'hold' END action
 FROM observed
), scored AS (
 SELECT *,result_r-cost/risk baseline,
  CASE WHEN action='exit' THEN ((exit_open-entry)*side-cost)/risk
       ELSE result_r-cost/risk END candidate,
  CASE WHEN action='exit' THEN proposed ELSE closed_at END candidate_at
 FROM decisions WHERE action NOT IN ('pending','invalid','missing')
), curves AS (
 SELECT *,sum(baseline) OVER (ORDER BY closed_at,id) b,
          sum(candidate) OVER (ORDER BY candidate_at,id) a FROM scored
), drawdowns AS (
 SELECT *,greatest(0,max(b) OVER (ORDER BY closed_at,id))-b bdd,
          greatest(0,max(a) OVER (ORDER BY candidate_at,id))-a add_r FROM curves
), summary AS (
SELECT (SELECT count(*) FROM decisions WHERE action='pending') pending,
 (SELECT count(*) FROM decisions WHERE action='invalid') invalid,
 (SELECT count(*) FROM decisions WHERE action='missing') missing,
 count(*) paired,count(*) FILTER (WHERE action='boundary') boundary,
 count(*) FILTER (WHERE action='exit') early,
 count(*) FILTER (WHERE action='exit' AND baseline>0 AND candidate<baseline) winners_cut,
 count(*) FILTER (WHERE action='exit' AND baseline<0 AND candidate>baseline) losses_reduced,
 round(avg(baseline),6) baseline_r,round(avg(candidate),6) candidate_r,
 max(bdd) baseline_drawdown_r,max(add_r) candidate_drawdown_r
FROM drawdowns
)
SELECT pending,invalid,missing,paired,boundary,early,winners_cut,losses_reduced,baseline_r,candidate_r,
 round(baseline_drawdown_r,6) AS baseline_drawdown_r,round(candidate_drawdown_r,6) AS candidate_drawdown_r
\if :{?min_pairs}
 ,CASE
  WHEN :'min_pairs'::bigint<1 OR :'min_exits'::bigint<1 THEN 'INVALID_MINIMUM'
  WHEN :'cost'::numeric<=0 OR :'cost'::numeric>='Infinity'::numeric THEN 'CHECK_COST'
  WHEN invalid+missing>0 THEN 'INCOMPLETE'
  WHEN pending>0 THEN 'UNRESOLVED'
  WHEN paired<:'min_pairs'::bigint OR early<:'min_exits'::bigint THEN 'SPARSE'
  WHEN candidate_r IS NULL OR baseline_r IS NULL OR candidate_drawdown_r IS NULL
    OR baseline_drawdown_r IS NULL OR candidate_r>='Infinity'::numeric
    OR baseline_r>='Infinity'::numeric THEN 'INCOMPLETE'
  WHEN candidate_r<=0 THEN 'NONPOSITIVE'
  WHEN candidate_r<=baseline_r THEN 'NO_GAIN'
  WHEN candidate_drawdown_r>baseline_drawdown_r THEN 'WORSE_DRAWDOWN'
  ELSE 'REVIEW_ONLY' END AS scenario
\endif
FROM summary;
