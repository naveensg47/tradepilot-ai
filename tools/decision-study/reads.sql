-- Source decisions only. An identical skip code over two closes does not prove a redundant call.
WITH sources AS (
 SELECT a.* FROM analysis_run a
 WHERE a.decided_at>=:'since'::timestamptz AND a.decided_at<:'until'::timestamptz
 AND NOT EXISTS (SELECT FROM ready_trade r WHERE r.fired_decision_id=a.id)
), calls AS (
 SELECT id,decided_at-lag(decided_at) OVER w AS spacing,
 skip_reason=lag(skip_reason) OVER w AS same_skip
 FROM sources WHERE ai_model IS NOT NULL
 WINDOW w AS (PARTITION BY symbol,timeframe,ai_model,prompt_version ORDER BY decided_at,id)
)
SELECT s.symbol,count(*) AS source_rows,count(c.id) AS model_rows,
 percentile_disc(0.95) WITHIN GROUP (ORDER BY ai_latency_ms) FILTER (WHERE c.id IS NOT NULL) AS latency_p95_ms,
 count(*) FILTER (WHERE spacing<interval '6 minutes') AS nearby_reads,
 count(*) FILTER (WHERE spacing<interval '6 minutes' AND same_skip) AS nearby_same_skip,
 count(*) FILTER (WHERE skip_reason='NO_CODE_SETUP') AS no_code,
 count(*) FILTER (WHERE skip_reason='NO_SETUP') AS no_setup,
 count(*) FILTER (WHERE skip_reason='LOW_REWARD_TO_RISK') AS low_reward,
 count(*) FILTER (WHERE outcome='SIGNAL') AS direct_signals
FROM sources s LEFT JOIN calls c ON c.id=s.id GROUP BY 1 ORDER BY 1;
