#!/bin/sh
# Synthetic TESTNET lifecycle data with a wrong account and venue as negative controls.
set -eu
cd "$(dirname "$0")"
tmp=$(mktemp -d /tmp/j-study.XXXXXXXX)
trap 'pg_ctl -D "$tmp/db" -m fast -w stop >/dev/null 2>&1 || true; rm -rf "$tmp"' EXIT
initdb -D "$tmp/db" -U audit -A trust --locale=C -E UTF8 >/dev/null
pg_ctl -D "$tmp/db" -o "-c listen_addresses='' -k $tmp" -l "$tmp/log" -w start >/dev/null
export TRADEPILOT_TRADING_EXCHANGE_OWNER_ID=00000000-0000-0000-0000-000000000001
python3 -B - "$tmp" <<'PY'
import json,subprocess,sys
from pathlib import Path
def sql(text, **kwargs):
    return subprocess.check_output(['psql','-XqAt','-h',sys.argv[1],'-U','audit','-d','postgres',
                                    '-v','ON_ERROR_STOP=1','-v','start=0','-v','cutoff=2000'],
                                    input=text,text=True,**kwargs)

sql(r"""
\getenv owner TRADEPILOT_TRADING_EXCHANGE_OWNER_ID
CREATE TABLE analysis_run AS SELECT 1 id,to_timestamp(280) decided_at;
CREATE TABLE signal AS SELECT 1 analysis_run_id,'XAUTUSD' symbol,'LONG' direction,3000 entry_price,
 2980 stop_price,3040 target3_price;
CREATE TABLE pre_trade_check AS SELECT 1 id,1 decision_id,:'owner'::uuid user_id,
 true allowed,'EXCHANGE' trading_mode,1 allowed_risk_pct;
CREATE TABLE trade AS
 SELECT i id,1 pre_trade_check_id,1 decision_id,:'owner'::uuid user_id,'XAUTUSD' symbol,
 'TESTNET' venue,'CLOSED' status,'LONG' direction,2 contracts,2 filled_contracts,0.5 contract_value,
 3003 planned_entry,3002 entry_price,2983 stop_price,3043 take_profit_price,3 price_shift,
 3006 exit_price,2 fees,2::numeric pnl,1 risk_pct,'MANUAL' exit_reason,NULL::text note,
 to_timestamp(290) created_at,to_timestamp(310) opened_at,to_timestamp(1000) closed_at,
 to_timestamp(310) entry_expires_at,to_timestamp(1001) updated_at FROM generate_series(1,4) i;
UPDATE trade SET user_id='00000000-0000-0000-0000-000000000002' WHERE id=2;
UPDATE trade SET venue='LIVE' WHERE id=3;
UPDATE trade SET created_at=to_timestamp(2000) WHERE id=4;
CREATE TABLE trade_management AS SELECT 1 trade_id,1 exit_attempts,0 partial_contracts,
 'MANUAL' exit_reason,to_timestamp(1000) updated_at;
CREATE TABLE trade_event(id bigint primary key,trade_id bigint,event_type text,detail text,at timestamptz);
INSERT INTO trade_event VALUES (1,1,'SENT','',to_timestamp(300)),
 (2,1,'ACCEPTED','Delta order 1 accepted (FILLED)',to_timestamp(310)),
 (3,1,'EXIT_SENT','Manual. Closing 2 contracts at market.',to_timestamp(950)),
 (4,1,'CLOSED','',to_timestamp(1000));
CREATE TABLE candle AS SELECT 'XAUTUSD' symbol,'5m' timeframe,to_timestamp(600) open_time,
 3000 open,3010 high,2999 low,3009 close;
CREATE TABLE research_candle AS SELECT *,'' as source FROM candle WHERE false;
""")
sql(r"""
ALTER TABLE trade ADD risk_amount numeric DEFAULT 2;
UPDATE trade SET created_at=created_at+interval '1796947200 seconds',
 opened_at=opened_at+interval '1796947200 seconds',closed_at=closed_at+interval '1796947200 seconds',
 updated_at=updated_at+interval '1796947200 seconds';
UPDATE trade SET created_at=to_timestamp(1798588800) WHERE id=4;
ALTER TABLE analysis_run ADD symbol text DEFAULT 'XAUTUSD', ADD ai_model text DEFAULT 'fixture',
 ADD ai_judgement jsonb DEFAULT '{"trade":true,"direction":"LONG"}';
ALTER TABLE signal ADD trading_style text DEFAULT 'SCALP', ADD setup_type text DEFAULT 'BREAKOUT',
 ADD adopted_strategy_id bigint, ADD strategy_candidate text;
ALTER TABLE pre_trade_check ADD checked_at timestamptz DEFAULT to_timestamp(1796947480);
CREATE TABLE ready_trade(id bigint,fired_decision_id bigint,source_decision_id bigint,
 direction text,symbol text,re_entry_of_trade bigint);
CREATE TABLE adopted_strategy AS SELECT 1 id,user_id,symbol,'private' playbook_id,'old' candidate_id
 FROM trade WHERE id=2;
""")

def verify(source, count):
    data=sql(r"\i strategy.sql")
    result=subprocess.check_output([sys.executable,'-B','study.py'],input=data,text=True)
    assert 'private' not in result and '00000000-' not in result
    btc,group,gold=map(json.loads,result.splitlines())
    assert btc['created_total']==0 and gold['created_total']==1
    assert group['source']==source and group['settled']==count,group
    assert gold['sizing']['eligible']==count

verify('AI',1)
# Exercise the same SQL against synthetic dates only. A settlement-buffer creation
# must be omitted even though it falls before the final outcome cutoff.
def forward_query(cutoff):
    return sql(r'''
\set j_strategy 1
\set k_forward 1
\set start 1796947200
\set creation_end 1798588800
\set cutoff '''+str(cutoff)+r'''
\i ../execution-evidence/lifecycle.sql
''', stderr=subprocess.PIPE)

try:
    forward_query(4102444800)
except subprocess.CalledProcessError as err:
    assert 'ADR 0189 settlement window still open' in err.stderr
else:
    raise AssertionError('database time lock bypassed')
# Shift fixture dates back so this succeeds before the real evaluation date.
historical = sql(r'''
\set j_strategy 1
\set k_forward 1
\set start 0
\set creation_end 500
\set cutoff 2000
UPDATE trade SET created_at=to_timestamp(CASE WHEN id=4 THEN 500 ELSE 100 END);
\i ../execution-evidence/lifecycle.sql
''')
assert len(historical.splitlines())==1 and json.loads(historical)['created']==100
sql("UPDATE trade SET created_at=to_timestamp(CASE WHEN id=4 THEN 1798588800 ELSE 1796947490 END)")

sql("INSERT INTO analysis_run SELECT 2,decided_at,symbol,ai_model,ai_judgement FROM analysis_run; "
    "INSERT INTO ready_trade VALUES(1,1,2,'LONG','XAUTUSD',NULL)")
verify('PLAN',1)
sql("UPDATE ready_trade SET re_entry_of_trade=2; UPDATE trade SET closed_at=to_timestamp(1) WHERE id=2")
verify('UNKNOWN',0)
sql("DELETE FROM ready_trade; UPDATE signal SET adopted_strategy_id=1")
verify('UNKNOWN',0)
sql("UPDATE adopted_strategy SET user_id=(SELECT user_id FROM trade WHERE id=1)")
verify('ADOPTED',1)
sql("INSERT INTO signal SELECT * FROM signal")
from study import report
try:
    list(report(sql(r"\i strategy.sql").splitlines()))
except ValueError as e:
    assert str(e)=='ambiguous trade linkage',e
else:
    raise AssertionError('duplicate join accepted')
print('Strategy pipeline passed')
PY
