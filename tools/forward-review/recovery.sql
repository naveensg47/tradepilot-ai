-- Aggregate operational health only. Judgments are not fills or matured research outcomes.
BEGIN ISOLATION LEVEL REPEATABLE READ READ ONLY;
SET LOCAL statement_timeout = '15s';
WITH reads AS (
  SELECT decided_at, skip_reason='AI_UNAVAILABLE' unavailable,
         skip_detail LIKE 'AI_ERROR: Claude API error 400%' rejected,
         skip_detail LIKE 'AI_REQUEST_BLOCKED:%' blocked,
         ai_judgement->>'trade' verdict
  FROM analysis_run
  WHERE timeframe='5m' AND symbol=:'symbol'
    AND decided_at>=to_timestamp(:cutoff)-interval '24 hours'
    AND decided_at<to_timestamp(:cutoff)
), boundary AS (
  SELECT max(decided_at) FILTER (WHERE rejected) last_error FROM reads
)
SELECT json_build_object(
  'last400Epoch',extract(epoch FROM last_error),
  'http400',count(*) FILTER (WHERE rejected),
  'locallyBlocked',count(*) FILTER (WHERE blocked),
  'subsequentUnavailable',count(*) FILTER (WHERE unavailable AND decided_at>last_error),
  'subsequentTradeVerdicts',count(*) FILTER (WHERE verdict='true' AND decided_at>last_error),
  'subsequentDeclines',count(*) FILTER (WHERE verdict='false' AND decided_at>last_error),
  'totalVerdicts',count(*) FILTER (WHERE verdict IN ('true','false')))
FROM boundary LEFT JOIN reads ON true GROUP BY last_error;
COMMIT;
