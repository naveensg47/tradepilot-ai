-- Run with psql -XqAt -v ON_ERROR_STOP=1 on a disposable PostgreSQL cluster.
BEGIN;
SET LOCAL search_path=pg_temp,pg_catalog;
SET LOCAL timezone='UTC';
\set since 2026-01-01
\set until 2026-01-02
\set market TEST
\set cost_floor 5
CREATE TEMP TABLE analysis_run(id int,symbol text,decided_at timestamptz,skip_reason text,skip_detail text,close_price numeric);
CREATE TEMP TABLE ready_trade(id int,symbol text,fired_decision_id int,status text,re_entry_of_trade int,trigger_price numeric,stop_price numeric,target1_price numeric,direction text,expires_at timestamptz);
CREATE TEMP TABLE research_candle(symbol text,timeframe text,open_time timestamptz,open numeric,high numeric,low numeric,close numeric);
INSERT INTO analysis_run VALUES
(1,'TEST','2026-01-01','LOW_REWARD_TO_RISK','The next level 103 is only 3 points away, less than 6 of the 10-point first target',100),
(2,'TEST','2026-01-01','LOW_REWARD_TO_RISK','The AI''s first target is only 4 points away; at least 5 points are needed to beat the costs',102),
(3,'TEST','2026-01-01','LOW_REWARD_TO_RISK','The AI''s first target is only 4 points away; at least 5 points are needed to beat the costs',98);
INSERT INTO ready_trade VALUES
(2,'TEST',2,'FIRED',null,100,95,106,'LONG','2026-01-01 00:03'),
(3,'TEST',3,'FIRED',null,100,105,94,'SHORT','2026-01-01 00:03');
INSERT INTO research_candle VALUES
('TEST','1m','2026-01-01 00:01',100,102,98,101),
('TEST','1m','2026-01-01 00:02',101,102,98,99);
\ir reward.sql
\ir fire-window.sql
UPDATE research_candle SET close=99 WHERE open_time='2026-01-01 00:01';
\ir fire-window.sql
UPDATE research_candle SET high=106,low=94;
\ir fire-window.sql
DELETE FROM research_candle WHERE open_time='2026-01-01 00:02';
\ir fire-window.sql
ROLLBACK;
