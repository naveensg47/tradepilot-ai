#!/bin/sh
set -eu
cd "$(dirname "$0")"
tmp=$(mktemp -d /tmp/tradepilot-study.XXXXXXXX)
trap 'pg_ctl -D "$tmp/db" -m fast -w stop >/dev/null 2>&1 || true; rm -rf "$tmp"' EXIT
initdb -D "$tmp/db" -A trust --locale=C -E UTF8 >/dev/null
pg_ctl -D "$tmp/db" -o "-c listen_addresses='' -k $tmp" -l "$tmp/log" -w start >/dev/null
export PGHOST="$tmp" PGDATABASE=postgres
psql -XqAt -v ON_ERROR_STOP=1 <<'SQL'
SET TIME ZONE 'UTC';
CREATE TABLE analysis_run AS SELECT n id,'BTCUSD' symbol,'fixture' ai_model,
 '{}'::jsonb ai_judgement,'2026-12-11'::timestamptz + (n-1)*interval '1 hour' decided_at,
 CASE WHEN n=2 THEN 'SKIPPED' ELSE 'SIGNAL' END outcome,
 CASE WHEN n=2 THEN 'ORDER_FLOW_AGAINST' END skip_reason FROM generate_series(1,6) n;
CREATE TABLE ready_trade AS SELECT id,1 source_decision_id,id fired_decision_id,symbol,
 'LONG' direction,'FIRED' status,100 trigger_price,95 price_at_arming,5 atr,90 stop_price,
 115 target1_price,decided_at-interval '1 minute' created_at,decided_at closed_at,
 decided_at+interval '1 hour' expires_at,CASE WHEN id=4 THEN 1 END re_entry_of_trade
 FROM analysis_run WHERE id>1;
INSERT INTO ready_trade SELECT 7,1,5,symbol,direction,status,trigger_price,price_at_arming,atr,
 stop_price,target1_price,created_at,closed_at,expires_at,NULL FROM ready_trade WHERE id=5;
UPDATE analysis_run SET decided_at='2026-12-30' WHERE id=6;
CREATE TABLE second_look AS SELECT 2 ready_trade_id,'BTCUSD' symbol,'LONG' direction,
 '2026-12-11 01:00'::timestamptz looked_at,2000 waited_ms;
CREATE TABLE research_candle AS SELECT 'BTCUSD' symbol,'5m' timeframe,t open_time,
 100 open,104 high,99 low,103 close,'delta:api.india.delta.exchange' source
 FROM generate_series('2026-12-11'::timestamptz,'2026-12-11 04:00',interval '5 minutes') t;
SQL
psql -XqAt -v ON_ERROR_STOP=1 -f flow_recovery.sql >"$tmp/rows"
python3 -B flow_recovery.py <"$tmp/rows" >"$tmp/report"
python3 -B - "$tmp/report" <<'PY'
import json,sys
with open(sys.argv[1]) as f:
    btc,gold=map(json.loads,f)
assert btc['fired']==2 and gold['fired']==0
assert btc['matched_signal_minus_veto']['n']==1
assert btc['matched_signal_minus_veto']['net_points']==0
assert btc['recovery_minus_flat']['active']==1
assert btc['recovery_minus_flat']['status']=='insufficient'
print('Flow pipeline verified')
PY
