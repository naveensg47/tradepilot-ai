BEGIN;
SET LOCAL timezone='UTC';
SET LOCAL search_path=pg_temp,pg_catalog;
CREATE TEMP TABLE analysis_run AS
 SELECT i id,'X' symbol,'5m' timeframe,'m' ai_model,'v' prompt_version,
 '2026-01-01'::timestamptz+i*interval '5 minutes' candle_open_time,
 '2026-01-01'::timestamptz+i*interval '5 minutes'+interval '301 seconds' decided_at,
 'RANGING' regime,100::numeric close_price,'SKIPPED' outcome,'NO_SETUP' skip_reason,
 '{"trade":false}'::jsonb ai_judgement,3 ai_input_tokens,2 ai_output_tokens,100 ai_latency_ms
 FROM generate_series(0,20) i;
CREATE TEMP TABLE ready_trade(source_decision_id int, symbol text, re_entry_of_trade int, fired_decision_id int);
INSERT INTO ready_trade VALUES(5,'X',NULL,NULL),(9,'X',NULL,13);
UPDATE analysis_run SET ai_judgement='{"trade":true}',outcome='SIGNAL',skip_reason=NULL WHERE id=8;
UPDATE analysis_run SET close_price=101 WHERE id=17;
UPDATE analysis_run SET prompt_version='other' WHERE id=19;
\ir call-audit.sql
ROLLBACK;
