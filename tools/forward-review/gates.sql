-- Keep plan triggers separate from direct five-minute reads. No free-text details.
BEGIN ISOLATION LEVEL REPEATABLE READ READ ONLY;
SET LOCAL statement_timeout = '30s';
WITH reads AS (
  SELECT a.id,a.symbol,a.decided_at,a.prompt_version,a.skip_reason,
         a.ai_judgement->>'trade' verdict,
         a.skip_detail LIKE 'AI_BUDGET_EXHAUSTED%' budget,
         EXISTS (SELECT FROM ready_trade r WHERE r.fired_decision_id=a.id
                 AND r.symbol=a.symbol) triggered
  FROM analysis_run a
  WHERE a.timeframe='5m' AND a.symbol IN ('BTCUSD','XAUTUSD')
    AND a.decided_at >= to_timestamp(:start) AND a.decided_at < to_timestamp(:cutoff)
), sequenced AS (
  SELECT *,lag(skip_reason) OVER w prior_reason,lag(decided_at) OVER w prior_time
  FROM reads WINDOW w AS (PARTITION BY symbol,triggered ORDER BY decided_at,id)
)
SELECT row_to_json(summary) FROM (
  SELECT symbol,triggered,prompt_version,skip_reason,count(*) decisions,
         count(*) FILTER (WHERE verdict='true') positives,
         count(*) FILTER (WHERE verdict='false') declines,
         count(*) FILTER (WHERE budget) budget_blocks,
         count(*) FILTER (WHERE NOT triggered AND prior_reason=skip_reason
          AND decided_at-prior_time < interval '7 minutes') repeated_direct
  FROM sequenced GROUP BY symbol,triggered,prompt_version,skip_reason ORDER BY 1,2,3,4
) summary;
ROLLBACK;
