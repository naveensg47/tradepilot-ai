-- Source verdicts only. Reconstruct SetupRules.SWEEP_RECLAIM(20) on the same feed.
-- Round-trip point cost supplied separately for each symbol. See judgment-pairs.md.
\if :{?conviction_report}
\else
\set conviction_report false
\endif
\if :{?intervention_report}
\else
\set intervention_report false
\endif
\if :{?role_paths}
\else
\set role_paths false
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
   WHERE s.issue IS NULL AND (s.side IS NOT NULL OR :'conviction_report'::boolean OR :'intervention_report'::boolean OR :'role_paths'::boolean)
 ) f
)
\if :role_paths
SELECT p.symbol,p.fee,p.side,p.ai,p.ai_judgement->'plan'->'stop' AS stop,
 p.ai_judgement->'plan'->'target1' AS target,r.trigger_price,r.price_at_arming,
 r.stop_price,r.target1_price,extract(epoch FROM r.expires_at-p.entry_at) AS lifetime,
 CASE WHEN p.issue IS NULL AND p.forward_count=12 AND p.entry_at+interval '1 hour'<=p.hi THEN
 (SELECT json_agg(json_build_array(b.open,b.high,b.low,b.close) ORDER BY b.open_time)
  FROM generate_series(0,11) g(i) JOIN candle b ON b.symbol=p.symbol AND b.timeframe='5m'
  AND b.open_time=p.entry_at+g.i*interval '5 minutes') END AS bars
FROM paired p LEFT JOIN LATERAL (
 SELECT r.* FROM ready_trade r WHERE r.source_decision_id=p.id AND r.symbol=p.symbol
 AND r.direction=CASE p.side WHEN 1 THEN 'LONG' WHEN -1 THEN 'SHORT' END
 AND r.created_at<=p.entry_at AND r.expires_at>p.entry_at AND r.re_entry_of_trade IS NULL
 ORDER BY r.created_at,r.id LIMIT 1
) r ON true;
\elif :intervention_report
, outcomes AS (
 SELECT symbol,ai_model,prompt_version,fee,
  CASE WHEN issue IS NOT NULL THEN issue
       WHEN forward_count<>12 OR entry_at+interval '1 hour'>hi THEN 'CENSORED'
       WHEN side IS NULL AND ai=0 THEN 'BOTH_FLAT'
       WHEN side IS NULL THEN 'AI_ONLY'
       ELSE cohort END intervention,
  CASE WHEN issue IS NULL AND forward_count=12 AND entry_at+interval '1 hour'<=hi THEN
    CASE WHEN side IS NULL THEN 0 ELSE side*move-fee END END technical,
  CASE WHEN issue IS NULL AND forward_count=12 AND entry_at+interval '1 hour'<=hi THEN
    CASE WHEN ai=0 THEN 0 ELSE ai*move-fee END END model_points
 FROM paired
), policies AS (
 SELECT *,CASE WHEN intervention='AGREE' THEN technical
               WHEN technical IS NOT NULL THEN 0 END AS agreement_only
 FROM outcomes
)
SELECT symbol,ai_model,prompt_version,fee,coalesce(intervention,'ALL') AS action,
 count(*) AS observations,count(technical) AS scored,
 count(*) FILTER (WHERE model_points>technical) AS better,
 count(*) FILTER (WHERE model_points<technical) AS worse,
 round(avg(technical),6) AS sweep_points,round(avg(agreement_only),6) AS agreement_points,
 round(avg(model_points),6) AS ai_points,round(avg(model_points-technical),6) AS paired_delta
FROM policies GROUP BY symbol,ai_model,prompt_version,fee,ROLLUP(intervention)
ORDER BY 1,2,3,4,5;
\elif :conviction_report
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
