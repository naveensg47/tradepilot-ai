-- Source verdicts only. Reconstruct SetupRules.SWEEP_RECLAIM(20) on the same feed.
-- Round-trip point cost supplied separately for each symbol. See judgment-pairs.md.
\if :{?conviction_report}
\else
\set conviction_report false
\endif
WITH inputs AS (
 SELECT :'since'::timestamptz lo, :'until'::timestamptz hi,
        :'symbol'::text symbol, :'cost'::numeric fee
), sources AS (
 SELECT a.*,p.hi,p.fee,
   date_bin('5 minutes',a.decided_at,timestamptz '2000-01-01 UTC')+interval '5 minutes' AS entry_at,
   CASE WHEN a.ai_judgement->'trade'='false'::jsonb AND a.ai_judgement->>'direction' IS NULL THEN 0
        WHEN a.ai_judgement->'trade'='true'::jsonb THEN
         CASE a.ai_judgement->>'direction' WHEN 'LONG' THEN 1 WHEN 'SHORT' THEN -1 END
   END AS ai
 FROM inputs p JOIN analysis_run a ON a.symbol=p.symbol
 WHERE a.timeframe='5m' AND a.decided_at>=p.lo AND a.decided_at<p.hi
   AND p.fee>=0 AND p.fee<'Infinity'::numeric AND a.ai_judgement IS NOT NULL
   AND NOT EXISTS (SELECT FROM ready_trade r WHERE r.fired_decision_id=a.id)
), setups AS (
 SELECT s.*,
   CASE WHEN c.low<h.floor_price AND c.close>h.floor_price AND c.close>c.open THEN 1
        WHEN c.high>h.ceiling AND c.close<h.ceiling AND c.close<c.open THEN -1 END AS side,
   CASE WHEN s.ai IS NULL THEN 'INVALID_VERDICT'
        WHEN s.decided_at<s.candle_open_time+interval '5 minutes'
          OR date_bin('5 minutes',s.candle_open_time,timestamptz '2000-01-01 UTC')<>s.candle_open_time
          THEN 'INVALID_TIME'
        WHEN c.close IS DISTINCT FROM s.close_price OR h.n<>20 THEN 'INCOMPLETE_HISTORY' END AS issue
 FROM sources s
 LEFT JOIN candle c ON c.symbol=s.symbol AND c.timeframe='5m' AND c.open_time=s.candle_open_time
 CROSS JOIN LATERAL (
   SELECT count(*) n,min(b.low) floor_price,max(b.high) ceiling
   FROM generate_series(1,20) g(i) JOIN candle b ON b.symbol=s.symbol AND b.timeframe='5m'
    AND b.open_time=s.candle_open_time-g.i*interval '5 minutes'
 ) h
), paired AS (
 SELECT s.*,f.move,f.n AS forward_count,
   coalesce(issue,CASE WHEN side IS NULL THEN 'NO_SWEEP'
    WHEN entry_at+interval '1 hour'>hi OR f.n<>12 THEN 'CENSORED'
    WHEN ai=0 THEN 'DECLINE' WHEN ai=side THEN 'AGREE' ELSE 'OPPOSE' END) AS cohort
 FROM setups s
 CROSS JOIN LATERAL (
   SELECT count(*) n,max(b.close) FILTER (WHERE g.i=11)-max(b.open) FILTER (WHERE g.i=0) AS move
   FROM generate_series(0,11) g(i) JOIN candle b ON b.symbol=s.symbol AND b.timeframe='5m'
    AND b.open_time=s.entry_at+g.i*interval '5 minutes' AND b.open_time+interval '5 minutes'<=s.hi
   WHERE s.issue IS NULL AND (s.side IS NOT NULL OR :'conviction_report'::boolean)
 ) f
)
\if :conviction_report
, directional AS (
 SELECT symbol,ai_model,prompt_version,fee,
   CASE WHEN ai_judgement->'conviction' IN ('1'::jsonb,'2'::jsonb,'3'::jsonb,'4'::jsonb,'5'::jsonb)
        THEN (ai_judgement->>'conviction')::numeric END rating,
   CASE WHEN issue IS NULL AND entry_at+interval '1 hour'<=hi AND forward_count=12
        THEN ai*move-fee END points
 FROM paired WHERE ai IN (-1,1)
)
SELECT symbol,ai_model,prompt_version,fee,rating,count(*) AS directional_reads,
 count(points) AS scored,count(*)-count(points) AS excluded,
 count(*) FILTER (WHERE points>0) AS positive,
 round(avg(points),6) AS mean_net_points,
 round(avg((points>0)::int),6) AS positive_fraction
FROM directional GROUP BY 1,2,3,4,5 ORDER BY 1,2,3,4,5;
\else
, scores AS (
 SELECT symbol,ai_model,prompt_version,fee,cohort,
  CASE WHEN cohort IN ('AGREE','DECLINE','OPPOSE') THEN side*move-fee END AS technical,
  CASE WHEN cohort IN ('AGREE','DECLINE','OPPOSE') THEN
    CASE WHEN ai=0 THEN 0 ELSE ai*move-fee END END AS verdict
 FROM paired
)
SELECT symbol,ai_model,prompt_version,fee,cohort,count(*) AS observations,
 round(avg(technical),6) AS technical_points,round(avg(verdict),6) AS verdict_points,
 round(avg(verdict-technical),6) AS delta_points
FROM scores GROUP BY 1,2,3,4,5 ORDER BY 1,2,3,4,5;
\endif
