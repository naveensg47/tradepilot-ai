BEGIN;
SET LOCAL search_path = pg_temp,pg_catalog;
SET LOCAL timezone='UTC';
CREATE TEMP TABLE signal(id int,analysis_run_id int,symbol text,direction text,
 activated_at timestamptz,closed_at timestamptz,entry_price numeric,stop_price numeric,
 target1_price numeric,risk_per_unit numeric,result_r numeric);
CREATE TEMP TABLE pre_trade_check(decision_id int,user_id uuid,allowed boolean,trading_mode text,checked_at timestamptz);
CREATE TEMP TABLE candle(symbol text,timeframe text,open_time timestamptz,open numeric,low numeric,high numeric,close numeric);
INSERT INTO signal SELECT i,i,'X',CASE WHEN i=2 THEN 'SHORT' ELSE 'LONG' END,
 t+interval '1 minute',CASE WHEN i=6 THEN NULL WHEN i=5 THEN t+interval '15 minutes' ELSE t+interval '30 minutes' END,
 100,CASE WHEN i=2 THEN 110 ELSE 90 END,CASE WHEN i=2 THEN 90 ELSE 110 END,10,
 CASE WHEN i=1 THEN -1 ELSE 1 END
 FROM generate_series(1,10) g(i) CROSS JOIN LATERAL (SELECT timestamptz '2001-01-01'+i*interval '1 hour' t) x;
INSERT INTO pre_trade_check SELECT id,CASE WHEN id=7 THEN gen_random_uuid() ELSE :'account'::uuid END,
 id<>8,CASE WHEN id=9 THEN 'LIVE' ELSE 'PAPER' END,activated_at FROM signal;
INSERT INTO pre_trade_check SELECT * FROM pre_trade_check WHERE decision_id=1;
INSERT INTO candle SELECT 'X','5m',date_trunc('hour',activated_at)+i*interval '5 minutes',
 CASE WHEN i=3 THEN CASE WHEN id=2 THEN 106 ELSE 94 END ELSE 100 END,
 CASE WHEN id=3 THEN 90 ELSE 93 END,107,
 CASE WHEN i=3 OR id=10 THEN 100 WHEN id=2 THEN 100+i*3 ELSE 100-i*3 END
 FROM signal CROSS JOIN generate_series(0,3) g(i) WHERE NOT (id=4 AND i=2);
\ir compare.sql
ROLLBACK;
