-- No account joins, raw model text, identifiers, prompts or order information in output.
BEGIN ISOLATION LEVEL REPEATABLE READ READ ONLY;
SET LOCAL TIME ZONE 'UTC';
COPY (
 WITH original AS (
   SELECT a.*, ai_judgement AS j, price_action AS pa,
     CASE timeframe WHEN '5m' THEN 300 WHEN '15m' THEN 900 WHEN '1h' THEN 3600 END AS seconds,
     EXISTS (SELECT 1 FROM ready_trade r WHERE r.source_decision_id=a.id
             AND r.re_entry_of_trade IS NULL) AS armed
   FROM analysis_run a
   WHERE symbol IN ('BTCUSD','XAUTUSD')
     AND decided_at >= '2026-12-11' AND decided_at < '2026-12-30'
     AND NOT EXISTS (SELECT 1 FROM ready_trade r WHERE r.fired_decision_id=a.id)
 ), evidence AS (
   SELECT *, lower(concat_ws(' ',j->>'summary',j->>'keyFactors')) AS words
   FROM original WHERE mod(extract(epoch FROM candle_open_time),seconds)=0
 )
 SELECT row_to_json(s) FROM (
   SELECT symbol, timeframe, seconds, extract(epoch FROM candle_open_time)+seconds AS boundary,
     extract(epoch FROM decided_at) AS decided, close_price AS price, outcome, skip_reason AS gate,
     CASE WHEN skip_reason='LOW_REWARD_TO_RISK' THEN
       CASE WHEN skip_detail ILIKE '%needed to beat the costs%' THEN 'cost floor'
         WHEN skip_detail ILIKE '%the next level % is only %' OR skip_detail ILIKE '%comes before the first target%' THEN 'nearby level'
         WHEN skip_detail ILIKE '%the stop behind the last swing%' THEN 'swing stop'
         WHEN skip_detail ILIKE '%reward%below%' THEN 'reward ratio'
         ELSE 'other' END END AS risk_detail,
     ai_model IS NOT NULL AS model, j->'trade' AS trade, j->>'direction' AS direction,
     j IS NOT NULL AS judged, armed,
     CASE WHEN jsonb_typeof(j->'readyTrades')='array' THEN jsonb_array_length(j->'readyTrades')>0
          ELSE false END AS proposed,
     pa->'above' AS levels_above, pa->'below' AS levels_below,
     pa->'setup'->>'direction' AS setup_direction, pa->'setup'->'target' AS setup_target,
     j->'plan'->'target1' AS target, pa->>'structure' AS local_structure,
     pa->>'higherStructure' AS higher_structure, pa->'above'->0->'price' AS above,
     pa->'below'->0->'price' AS below,
     array_remove(ARRAY[
       CASE WHEN words ~ '(weak|low|thin|light|little|no|below.average|poor|quiet) (trading )?volume|volume (is )?(weak|low|thin|below|only|light)|thin liquidity' THEN 'activity' END,
       CASE WHEN words ~ 'middle of|mid.range|too close to|right (at|into)|little room|near (support|resistance)' THEN 'location' END,
       CASE WHEN words ~ 'conflict|disagree|mixed signals|mixed trend|not aligned|against the trend|opposing' THEN 'disagreement' END,
       CASE WHEN words ~ 'wait for|waiting for|no confirmation|not confirmed|needs? (a )?(break|close|retest)|unconfirmed' THEN 'confirmation' END,
       CASE WHEN words ~ 'overbought|oversold|stretched|extended|chasing|too late' THEN 'extension' END,
       CASE WHEN words ~ '\mfees?\M|slippage|trading cost|risk.reward|reward.to.risk|poor r:r' THEN 'risk or cost' END
     ],NULL) AS mentions
   FROM evidence ORDER BY decided_at,id
 ) s
) TO STDOUT WITH CSV;
COPY (
 SELECT symbol,verdict,count(*) FROM second_look WHERE looked_at >= '2026-12-11'
 AND looked_at < '2026-12-30' AND symbol IN ('BTCUSD','XAUTUSD') GROUP BY 1,2
) TO STDOUT WITH CSV;
ROLLBACK;
