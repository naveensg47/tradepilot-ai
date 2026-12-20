-- Non-overlapping UTC quarter-hours prevent a hypothetical skipped call becoming an input.
WITH reads AS (
 SELECT a.*, EXISTS(SELECT FROM ready_trade r WHERE r.source_decision_id=a.id
   AND r.symbol=a.symbol AND r.re_entry_of_trade IS NULL) AS armed
 FROM analysis_run a
 WHERE a.timeframe='5m' AND a.ai_model IS NOT NULL AND a.symbol=:'symbol'
 AND a.decided_at>=:'since'::timestamptz AND a.decided_at<:'until'::timestamptz
 AND NOT EXISTS(SELECT FROM ready_trade r WHERE r.fired_decision_id=a.id)
), history AS (
 SELECT *,coalesce(ai_judgement->'trade'='false'::jsonb
   AND ai_judgement->>'direction' IS NULL AND outcome='SKIPPED'
   AND NOT armed AND decided_at>=candle_open_time+interval '5 minutes'
   AND decided_at<candle_open_time+interval '10 minutes',false) AS declined
 FROM reads
), audit AS (
 SELECT c.*,coalesce(
   date_bin('15 minutes',c.candle_open_time,timestamptz '2000-01-01 UTC')
     +interval '10 minutes'=c.candle_open_time
   AND c.decided_at>=c.candle_open_time+interval '5 minutes'
   AND a.declined AND b.declined AND a.skip_reason=b.skip_reason
   AND a.regime=b.regime AND b.regime=c.regime
   AND a.prompt_version=b.prompt_version AND b.prompt_version=c.prompt_version
   AND a.ai_model=b.ai_model AND b.ai_model=c.ai_model
   AND a.close_price>0 AND b.close_price>0 AND c.close_price>0
   AND abs(b.close_price-a.close_price)<=a.close_price*0.001
   AND abs(c.close_price-b.close_price)<=b.close_price*0.001,false) AS candidate
 FROM history c
 LEFT JOIN history b ON b.candle_open_time=c.candle_open_time-interval '5 minutes'
 LEFT JOIN history a ON a.candle_open_time=c.candle_open_time-interval '10 minutes'
)
SELECT symbol,count(*) AS recorded,
 count(*) FILTER(WHERE candidate) AS candidates,
 count(*) FILTER(WHERE candidate AND declined) AS repeated_declines,
 count(*) FILTER(WHERE candidate AND outcome='SIGNAL') AS signals,
 count(*) FILTER(WHERE candidate AND armed) AS plans,
 count(*) FILTER(WHERE candidate AND ai_judgement->'trade'='true'::jsonb) AS directional,
 count(*) FILTER(WHERE candidate AND ai_judgement IS NULL) AS missing,
 sum(ai_input_tokens::bigint+ai_output_tokens) FILTER(WHERE candidate) AS observed_tokens,
 sum(ai_latency_ms) FILTER(WHERE candidate) AS observed_ms
FROM audit GROUP BY symbol;
