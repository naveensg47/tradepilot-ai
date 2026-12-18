-- Isolated temporary relations shadow all application tables.
BEGIN;
SET LOCAL search_path = pg_temp, pg_catalog;
SET LOCAL timezone='UTC';
CREATE TEMP TABLE analysis_run(id int,symbol text,timeframe text,ai_model text,prompt_version text,ai_latency_ms int,decided_at timestamptz,outcome text,skip_reason text);
CREATE TEMP TABLE ready_trade(source_decision_id int,fired_decision_id int,created_at timestamptz,closed_at timestamptz,status text,closed_detail text,re_entry_of_trade int);
CREATE TEMP TABLE pre_trade_check(id int,decision_id int,user_id uuid,checked_at timestamptz,allowed boolean,vetoes jsonb);
CREATE TEMP TABLE trade(id int,pre_trade_check_id int,user_id uuid,created_at timestamptz,opened_at timestamptz);
INSERT INTO analysis_run SELECT n,'XAUTUSD','5m','fixture','p1',500,'2026-01-01',
CASE WHEN n IN (1,4) THEN 'SKIPPED' ELSE 'SIGNAL' END,
CASE WHEN n=1 THEN 'NO_CODE_SETUP' WHEN n=4 THEN 'NO_DATA' END
FROM generate_series(1,7) n;
INSERT INTO ready_trade VALUES
(1,2,'2026-01-01','2026-01-01','FIRED',null,null),
(1,null,'2026-01-01','2026-01-01','EXPIRED','not chasing',null),
(1,null,'2026-01-01','2026-01-03','EXPIRED','not chasing',null);
INSERT INTO pre_trade_check VALUES
(1,2,:'account','2026-01-01',false,'[{"code":"B"},{"code":"A"}]'),
(2,2,'00000000-0000-0000-0000-000000000002','2026-01-01',true,'[]'),
(3,3,:'account','2026-01-01',true,'[]'),
(4,5,:'account','2026-01-01',true,'[]'),
(5,6,:'account','2026-01-01',true,'[]');
INSERT INTO trade VALUES
(1,2,'00000000-0000-0000-0000-000000000002','2026-01-01','2026-01-01'),
(2,3,:'account','2026-01-01','2026-01-01'),
(3,4,:'account','2026-01-01','2026-01-03');
\ir gates.sql
ROLLBACK;
