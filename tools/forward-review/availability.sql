-- No prompt, private account, order, or free-text error fields leave the database.
BEGIN ISOLATION LEVEL REPEATABLE READ READ ONLY;
SET LOCAL statement_timeout = '30s';
SELECT json_build_object(
  'entry', extract(epoch FROM f.entry_at), 'snapshot',f.snapshot,
  'selection',f.selection,
  'outcome',CASE WHEN f.resolved_at<=to_timestamp(:cutoff) THEN f.outcome END,
  'source',CASE WHEN a.id IS NULL THEN 'unlinked'
    WHEN a.skip_detail LIKE 'AI_ERROR: Claude API error 400%' THEN 'http400'
    WHEN a.skip_reason='AI_UNAVAILABLE' THEN 'unavailable' ELSE 'other' END,
  'open',bars.price,'high',bars.high,'low',bars.low,'bars',bars.n)
FROM forward_evidence f
LEFT JOIN analysis_run a ON a.id=f.decision_id AND a.symbol=f.symbol
  AND a.timeframe='5m' AND a.candle_open_time=f.entry_at-interval '10 minutes'
  AND a.decided_at<=f.captured_at
CROSS JOIN LATERAL (
  SELECT count(DISTINCT c.open_time) n,
    max(c.open) FILTER (WHERE c.open_time=f.entry_at) price,
    max(c.high) high,min(c.low) low
  FROM candle c WHERE c.symbol=f.symbol AND c.timeframe='5m'
    AND c.open_time>=f.entry_at AND c.open_time<f.entry_at+interval '1 hour'
    AND mod(extract(epoch FROM c.open_time),300)=0
    AND c.low>0 AND c.open BETWEEN c.low AND c.high AND c.close BETWEEN c.low AND c.high
) bars
WHERE f.symbol=:'symbol' AND f.entry_at>=to_timestamp(:start)
  AND f.entry_at<to_timestamp(:finish)
ORDER BY f.entry_at;
COMMIT;
