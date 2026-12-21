#!/bin/sh
set -eu
cd "$(dirname "$0")"
tmp=$(mktemp -d /tmp/tradepilot-study.XXXXXXXX)
trap 'pg_ctl -D "$tmp/db" -m fast -w stop >/dev/null 2>&1 || true; rm -rf "$tmp"' EXIT
initdb -D "$tmp/db" -A trust --locale=C -E UTF8 >/dev/null
pg_ctl -D "$tmp/db" -o "-c listen_addresses='' -k $tmp" -l "$tmp/log" -w start >/dev/null
psql -XqAt -h "$tmp" -d postgres -v ON_ERROR_STOP=1 -v account=A -v symbol=X -v since=2026-01-01 -v until=2026-01-02 <<'SQL' > "$tmp/result"
CREATE TABLE analysis_run(id int,symbol text,timeframe text,candle_open_time timestamptz,decided_at timestamptz);
CREATE TABLE forward_evidence(decision_id int,symbol text,entry_at timestamptz);
CREATE TABLE ready_trade(source_decision_id int,fired_decision_id int,symbol text,re_entry_of_trade int);
CREATE TABLE pre_trade_check(id int,decision_id int,user_id text,trading_mode text,checked_at timestamptz,allowed boolean);
CREATE TABLE signal(analysis_run_id int,symbol text,timeframe text,activated_at timestamptz,status text,closed_at timestamptz,result_r numeric);
CREATE TABLE trade(pre_trade_check_id int,user_id text,symbol text,status text,opened_at timestamptz,pnl numeric,closed_at timestamptz);
INSERT INTO analysis_run VALUES(1,'X','5m','2026-01-01','2026-01-01 00:06');
INSERT INTO forward_evidence VALUES(1,'X','2026-01-01 00:10');
INSERT INTO ready_trade VALUES(1,2,'X',null);
INSERT INTO pre_trade_check VALUES(1,1,'A','PAPER','2026-01-01 00:07',true),
(2,2,'A','EXCHANGE','2026-01-01 00:10',true),(3,1,'B','PAPER','2026-01-01 00:07',true),
(4,1,'A','EXCHANGE','2026-01-02 00:05',true);
INSERT INTO signal VALUES(1,'X','5m','2026-01-01 00:07:10','STOPPED','2026-01-01 00:12',-1);
INSERT INTO trade VALUES(2,'A','X','CLOSED','2026-01-01 00:12',5,'2026-01-01 00:20'),
(2,'B','X','CLOSED','2026-01-01 00:11',100,'2026-01-01 00:15'),
(4,'A','X','CLOSED','2026-01-02 00:06',7,'2026-01-02 00:09');
\i latency.sql
SQL
diff -u - "$tmp/result" <<'EXPECTED'
direct|PAPER|within_60s|1|1|-1|0||60|10|70
plan|EXCHANGE|over_60s|1|0||1|5|240|120|360
EXPECTED
