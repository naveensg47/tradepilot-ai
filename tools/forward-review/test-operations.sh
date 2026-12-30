#!/bin/sh
# Synthetic data only. No TCP listener or access to the configured account.
set -eu
cd "$(dirname "$0")"
tmp=$(mktemp -d /tmp/h-ops.XXXXXXXX)
trap 'pg_ctl -D "$tmp/db" -m fast -w stop >/dev/null 2>&1 || true; rm -rf "$tmp"' EXIT
initdb -D "$tmp/db" -U audit -A trust --locale=C -E UTF8 >/dev/null
pg_ctl -D "$tmp/db" -o "-c listen_addresses='' -k $tmp" -l "$tmp/log" -w start >/dev/null
export TRADEPILOT_TRADING_EXCHANGE_OWNER_ID=00000000-0000-0000-0000-000000000001
psql -XqAt -h "$tmp" -U audit -d postgres -v ON_ERROR_STOP=1 -v start=0 -v cutoff=100 <<'SQL' > "$tmp/out"
\getenv owner TRADEPILOT_TRADING_EXCHANGE_OWNER_ID
CREATE TABLE analysis_run AS SELECT i id,'BTCUSD' symbol FROM generate_series(1,4) i;
CREATE TABLE pre_trade_check AS
 SELECT i id,i decision_id,:'owner'::uuid user_id,'EXCHANGE' trading_mode,
        to_timestamp(i) checked_at,i=1 allowed,2 allowed_risk_pct,
        CASE WHEN i=1 THEN '[]' ELSE '[{"code":"LOW_SCORE"},{"code":"PAUSED"}]' END::jsonb vetoes
 FROM generate_series(1,4) i;
UPDATE pre_trade_check SET allowed=true WHERE id=4;
CREATE TABLE trade AS
 SELECT i id,1 pre_trade_check_id,1 decision_id,:'owner'::uuid user_id,'BTCUSD' symbol,
   'TESTNET' venue,'CLOSED' status,'LONG' direction,2 filled_contracts,0.5 contract_value,
   100 planned_entry,101 entry_price,90 stop_price,102 exit_price,2 fees,-1 pnl,1 risk_pct,
   to_timestamp(4) opened_at,to_timestamp(90) closed_at
 FROM generate_series(1,5) i;
UPDATE trade SET direction='SHORT',stop_price=110,entry_price=99,exit_price=95,fees=NULL,risk_pct=3 WHERE id=2;
UPDATE trade SET venue='LIVE' WHERE id=3;
UPDATE trade SET user_id='00000000-0000-0000-0000-000000000002' WHERE id=4;
UPDATE trade SET opened_at=to_timestamp(100) WHERE id=5;
CREATE TABLE trade_management AS SELECT id trade_id,stop_price stop_now,
 to_timestamp(12) target1_hit_at,NULL::timestamptz target2_hit_at,id-1 partial_contracts,to_timestamp(20) updated_at
 FROM trade;
CREATE TABLE trade_event AS SELECT i trade_id,to_timestamp(12) at,'PARTIAL_EXIT' event_type,
 CASE WHEN i=1 THEN 'Target 1 (110) reached at 111.' ELSE 'Target 2: took 1 of 2 contracts off at 96; 1 stay open.' END detail
 FROM generate_series(1,2) i;
INSERT INTO trade_event VALUES (1,to_timestamp(13),'STOP_MOVED','Trail: 90 to 91.'),
 (2,to_timestamp(14),'STOP_MOVED','Trail: 110 to 111.'),
 (2,to_timestamp(15),'STOP_MOVED','unrecognized');
\i operations.sql
SQL
python3 - "$tmp/out" <<'PY'
import json,sys
with open(sys.argv[1]) as f:
    *checks, fills = map(json.loads, f)
assert sum(r['checks'] for r in checks)==4
assert sum(r['inconsistent'] for r in checks)==1
assert sum(r['overlap'] for r in checks)==3
assert sum(r['consecutive_under_7m'] for r in checks)==1
assert fills['opened']==fills['adverse_entries']==2
assert fills['mean_entry_slip_points']==1
assert fills['risk_over_approval']==fills['fees_n']==fills['fee_erased_gain']==1
assert fills['partial_fill_n']==fills['target_or_refusal_only']==1
assert fills['fill_note_disagreement']==fills['unreconciled']==0
assert fills['stop_moves']==3 and fills['unparsed_moves']==fills['non_tightening_moves']==1
print('Synthetic execution audit passed')
PY
