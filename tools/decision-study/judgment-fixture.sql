BEGIN;
SET LOCAL search_path = pg_temp, pg_catalog;
SET LOCAL timezone='UTC';
CREATE TEMP TABLE analysis_run(id int,symbol text,timeframe text,ai_model text,prompt_version text,
 candle_open_time timestamptz, decided_at timestamptz,close_price numeric,ai_judgement jsonb);
CREATE TEMP TABLE ready_trade(fired_decision_id int,id int,source_decision_id int,symbol text,direction text,created_at timestamptz,expires_at timestamptz,re_entry_of_trade int,trigger_price numeric,price_at_arming numeric,stop_price numeric,target1_price numeric);
CREATE TEMP TABLE candle(symbol text,timeframe text,open_time timestamptz,open numeric,high numeric,low numeric,close numeric);
INSERT INTO candle
 SELECT 'X','5m',t,100,102,98,100 FROM generate_series(timestamptz '2026-01-01',
 '2026-01-01 23:55',interval '5 minutes') t;
INSERT INTO analysis_run
 SELECT i,'X','5m','fixture','p1',t,t+interval '5 minutes',CASE WHEN i=3 THEN 99 WHEN i=5 THEN 100 ELSE 101 END,
 CASE WHEN i=2 THEN '{"trade":false}' WHEN i=6 THEN '{}' ELSE '{"trade":true,"direction":"LONG"}' END::jsonb
 FROM generate_series(1,7) g(i) CROSS JOIN LATERAL (SELECT timestamptz '2026-01-01'+i*interval '3 hours' t) a;
INSERT INTO ready_trade VALUES (7);
INSERT INTO ready_trade SELECT NULL,1,id,symbol,'LONG',decided_at,decided_at+interval '1 hour',NULL,101,100,95,106 FROM analysis_run WHERE id=2;
UPDATE candle c SET low=97,high=103,close=a.close_price FROM analysis_run a
 WHERE a.id<>5 AND c.open_time=a.candle_open_time;
-- The decision boundary open must never be used.
UPDATE candle c SET open=101 FROM analysis_run a WHERE c.open_time=a.decided_at;
UPDATE candle c SET close=102 FROM analysis_run a WHERE c.open_time=a.decided_at+interval '60 minutes';
DELETE FROM candle WHERE open_time='2026-01-01 12:25';
INSERT INTO analysis_run SELECT 8,symbol,timeframe,ai_model,prompt_version,candle_open_time,decided_at,999,ai_judgement FROM analysis_run WHERE id=1;
INSERT INTO analysis_run SELECT 9,symbol,timeframe,ai_model,prompt_version,candle_open_time,candle_open_time,close_price,ai_judgement FROM analysis_run WHERE id=1;
UPDATE analysis_run SET ai_judgement=ai_judgement || jsonb_build_object('conviction',CASE WHEN id IN (1,4,5) THEN 5 WHEN id=3 THEN 2 ELSE 0 END) WHERE id<>6;
UPDATE analysis_run SET ai_judgement=jsonb_set(ai_judgement,'{direction}','"SHORT"') WHERE id=5;
\ir judgment-pairs.sql
ROLLBACK;
