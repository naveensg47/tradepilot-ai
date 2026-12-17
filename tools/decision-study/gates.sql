-- Read-only PostgreSQL diagnostic. Supply account, since and until as psql variables.
-- One path per original plan, direct signal or decision with neither. Never sum as reads.
WITH bounds AS (
 SELECT :'account'::uuid AS owner_id, :'since'::timestamptz AS lo, :'until'::timestamptz AS hi
), reads AS (
 SELECT a.*, b.owner_id, b.hi
 FROM analysis_run a CROSS JOIN bounds b
 WHERE a.decided_at >= b.lo AND a.decided_at < b.hi
 AND NOT EXISTS (SELECT FROM ready_trade x WHERE x.fired_decision_id=a.id)
), paths AS (
 SELECT a.id AS source_id,a.symbol,a.timeframe,a.ai_model,a.prompt_version,a.ai_latency_ms,
        a.owner_id,a.hi,'PLAN' AS route,
        CASE WHEN r.closed_at >= a.hi THEN 'WAITING'
             WHEN r.status='EXPIRED' AND r.closed_detail LIKE '%not chasing%' THEN 'CHASED'
             ELSE r.status END AS plan_end,
        f.id AS decision_id, f.outcome, f.skip_reason
 FROM reads a JOIN ready_trade r ON r.source_decision_id=a.id
 LEFT JOIN analysis_run f ON f.id=r.fired_decision_id AND f.decided_at<a.hi AND r.closed_at<a.hi
 WHERE r.created_at<a.hi AND r.re_entry_of_trade IS NULL
 UNION ALL
 SELECT a.id,a.symbol,a.timeframe,a.ai_model,a.prompt_version,a.ai_latency_ms,a.owner_id,a.hi,
        'DIRECT',NULL,a.id,a.outcome,a.skip_reason
 FROM reads a WHERE a.outcome='SIGNAL' OR NOT EXISTS (
   SELECT FROM ready_trade r WHERE r.source_decision_id=a.id AND r.created_at<a.hi
   AND r.re_entry_of_trade IS NULL)
), traced AS (
 SELECT p.*,
 CASE WHEN plan_end IS NOT NULL AND plan_end<>'FIRED' THEN 'PLAN_'||plan_end
      WHEN p.outcome IS NULL THEN 'MISSING_FIRE_DECISION'
      WHEN p.outcome='SKIPPED' THEN 'ANALYSIS_'||p.skip_reason
      WHEN c.id IS NULL THEN 'NO_ACCOUNT_CHECK'
      WHEN NOT c.allowed THEN 'RISK_VETO'
      WHEN t.id IS NULL THEN 'ALLOWED_NO_TRADE_RECORD'
      WHEN t.opened_at < p.hi THEN 'ENTRY_RECORDED'
      ELSE 'NO_RECORDED_ENTRY' END AS gate,
 CASE WHEN NOT c.allowed THEN (
    SELECT string_agg(DISTINCT v->>'code', ',' ORDER BY v->>'code')
    FROM jsonb_array_elements(c.vetoes) v) END AS veto_codes
 FROM paths p
 LEFT JOIN pre_trade_check c ON c.decision_id=p.decision_id
   AND c.user_id=p.owner_id AND c.checked_at<p.hi
 LEFT JOIN trade t ON t.pre_trade_check_id=c.id AND t.user_id=p.owner_id AND t.created_at<p.hi
)
SELECT symbol,timeframe,route,gate,veto_codes,ai_model,prompt_version,
 count(*) AS paths,count(DISTINCT source_id) AS sources,
 percentile_disc(0.95) WITHIN GROUP (ORDER BY ai_latency_ms) AS path_p95_ms
FROM traced
GROUP BY symbol,timeframe,route,gate,veto_codes,ai_model,prompt_version
ORDER BY paths DESC,symbol,timeframe,route,gate,veto_codes,ai_model,prompt_version;
