-- Private pipe only. Count missing captures too, including pre-V84 reads.
BEGIN READ ONLY;
SET LOCAL TIME ZONE 'UTC';
SELECT json_build_object(
 'symbol',a.symbol,'timeframe',a.timeframe,'candle',a.candle_open_time,
 'version',a.prompt_version,'model',a.ai_model,'brief',f.facts->>'brief',
 'envelope',r.envelope,'sha256',r.sha256)
FROM analysis_run a
JOIN ai_read_facts f ON f.analysis_run_id=a.id
LEFT JOIN ai_read_replay r ON r.analysis_run_id=a.id
WHERE a.symbol IN ('BTCUSD','XAUTUSD') AND (a.ai_model IS NOT NULL OR r.analysis_run_id IS NOT NULL)
ORDER BY a.id;
ROLLBACK;
