#!/bin/sh
# Synthetic TESTNET lifecycle data with a wrong account and venue as negative controls.
set -eu
cd "$(dirname "$0")"
tmp=$(mktemp -d /tmp/i-capture.XXXXXXXX)
trap 'pg_ctl -D "$tmp/db" -m fast -w stop >/dev/null 2>&1 || true; rm -rf "$tmp"' EXIT
initdb -D "$tmp/db" -U audit -A trust --locale=C -E UTF8 >/dev/null
pg_ctl -D "$tmp/db" -o "-c listen_addresses='' -k $tmp" -l "$tmp/log" -w start >/dev/null
export TRADEPILOT_TRADING_EXCHANGE_OWNER_ID=00000000-0000-0000-0000-000000000001
python3 -B - "$tmp" <<'PY'
import json,subprocess,sys
from pathlib import Path
def sql(text):
    return subprocess.check_output(['psql','-XqAt','-h',sys.argv[1],'-U','audit','-d','postgres',
                                    '-v','ON_ERROR_STOP=1','-v','start=0','-v','cutoff=2000'],
                                    input=text,text=True)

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
 3006 exit_price,2 fees,2 pnl,1 risk_pct,'MANUAL' exit_reason,NULL::text note,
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
def run():
    records=sql(Path('lifecycle.sql').read_text())
    lines=subprocess.check_output([sys.executable,'-B','lifecycle.py'],input=records,text=True)
    assert 'Manual.' not in lines and 'Delta order' not in lines
    btc,gold=map(json.loads,lines.splitlines())
    assert not btc['counts'] and gold['counts']['created']==1
    assert gold['counts']['reconciled']==gold['counts']['positive_peak']==1
    assert not any(k.endswith('_disagreement') for k in gold['counts'])
    return gold['measurements']
assert 'send_spread' not in run()
sql(Path('../../backend/app/src/main/resources/db/migration/V85__execution_quotes.sql').read_text()+"""
INSERT INTO execution_quote SELECT id,at,at,at,'BOOK',3000,3002 FROM trade_event;
""")
m=run()
assert m['entry_from_mid']['mean']==1 and m['managed_exit_from_mid']['mean']==-5
assert m['first_fill_seen_spread']['mean']==2 and m['closed_seen_spread']['mean']==2
assert m['round_trip_fee_points']['mean']==2
print('Lifecycle pipeline verified before and after V85, including account and venue isolation')
PY
