#!/bin/sh
set -eu
cd "$(dirname "$0")"
tmp=$(mktemp -d /tmp/tradepilot-study.XXXXXXXX)
trap 'pg_ctl -D "$tmp/db" -m fast -w stop >/dev/null 2>&1 || true; rm -rf "$tmp"' EXIT
initdb -D "$tmp/db" -A trust --locale=C -E UTF8 >/dev/null
pg_ctl -D "$tmp/db" -o "-c listen_addresses='' -k $tmp" -l "$tmp/log" -w start >/dev/null
export PGHOST="$tmp" PGDATABASE=postgres
export TRADEPILOT_TRADING_EXCHANGE_OWNER_ID=00000000-0000-0000-0000-000000000001
psql -XqAt -v ON_ERROR_STOP=1 <<'SQL'
\getenv owner TRADEPILOT_TRADING_EXCHANGE_OWNER_ID
SET TIME ZONE 'UTC';
CREATE TABLE analysis_run AS SELECT n AS id,'BTCUSD' symbol,'model' ai_model,
 '{"readyTrades":[{}]}'::jsonb ai_judgement,'2026-12-12'::timestamptz + (n-1)*interval '5 minutes' decided_at,
 'SIGNAL' outcome,NULL::text skip_reason FROM generate_series(1,2) n;
CREATE TABLE ready_trade AS SELECT 1 id,1 source_decision_id,2 fired_decision_id,
 'BTCUSD' symbol,'LONG' direction,'FIRED' status,100 trigger_price,95 price_at_arming,
 5 atr,90 stop_price,105 target1_price,'2026-12-12'::timestamptz created_at,
 '2026-12-12 00:30'::timestamptz expires_at,'2026-12-12 00:04'::timestamptz closed_at,
 'fixture' closed_detail,NULL::int re_entry_of_trade;
CREATE TABLE second_look AS SELECT 1 ready_trade_id,'BTCUSD' symbol,'LONG' direction,
 'ENTER' verdict,2000 waited_ms,'2026-12-12 00:05'::timestamptz looked_at;
CREATE TABLE pre_trade_check AS SELECT n id,2 decision_id,
 CASE WHEN n=1 THEN :'owner'::uuid ELSE '00000000-0000-0000-0000-000000000002'::uuid END user_id,
 true allowed,'EXCHANGE' trading_mode,'[]'::jsonb vetoes,'2026-12-12 00:06'::timestamptz checked_at
 FROM generate_series(1,2) n;
CREATE TABLE trade AS SELECT id pre_trade_check_id,user_id,decision_id,'TESTNET' venue,
 'BTCUSD' symbol,'LONG' direction,checked_at created_at,checked_at+interval '1 minute' opened_at,
 checked_at+interval '2 minutes' updated_at,1 filled_contracts,1 contracts,102 entry_price,1 price_shift
 FROM pre_trade_check;
CREATE TABLE research_candle(symbol text,open_time timestamptz,low numeric,high numeric,source text,timeframe text);
SQL
python3 -B - <<'PY'
import json, subprocess, sys
def run():
    raw=subprocess.check_output(['psql','-XqAt','-v','ON_ERROR_STOP=1','-f','plan_conversion.sql'])
    result=subprocess.check_output([sys.executable,'-B','plan_conversion.py'],input=raw)
    assert b'fixture' not in raw and b'00000000-' not in raw
    btc,gold=map(json.loads,result.splitlines())
    assert gold['plan_rows']==0 and btc['reads']==dict(proposing_reads=1,armed_reads=1)
    return btc
btc=run()
assert btc['groups']['conversion']['fill']==1
assert btc['metrics']['adverse_fill_points']['median']==1
assert btc['metrics']['review_seconds']['median']==2
for change, finding in [("UPDATE trade SET venue='LIVE' WHERE pre_trade_check_id=1",'no_testnet_order'),
        ("UPDATE trade SET venue='TESTNET',updated_at='2026-12-31'",'later_update'),
        ("UPDATE pre_trade_check SET allowed=false WHERE id=1",'veto')]:
    subprocess.check_call(['psql','-XqAt','-v','ON_ERROR_STOP=1','-c',change])
    assert run()['groups']['fired_exit']=={finding:1}
print('Plan pipeline verified')
PY
