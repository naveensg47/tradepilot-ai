#!/bin/sh
# Isolated timestamp-only database. No price, account or result columns.
set -eu
cd "$(dirname "$0")"
tmp=$(mktemp -d /tmp/l-input.XXXXXXXX)
trap 'pg_ctl -D "$tmp/db" -m fast -w stop >/dev/null 2>&1 || true; rm -rf "$tmp"' EXIT
initdb -D "$tmp/db" -U audit -A trust --locale=C -E UTF8 >/dev/null
pg_ctl -D "$tmp/db" -o "-c listen_addresses='' -k $tmp" -l "$tmp/log" -w start >/dev/null
export PGHOST="$tmp" PGUSER=audit PGDATABASE=postgres
python3 -B - <<'PY'
import subprocess
import audit as a

subprocess.run(['psql','-XqAt','-v','ON_ERROR_STOP=1'], input=f"""
CREATE TABLE research_candle(symbol text, timeframe text, open_time timestamptz,
 source text DEFAULT 'delta:api.india.delta.exchange');
INSERT INTO research_candle VALUES ('XAUTUSD','5m',to_timestamp({a.WARM}),'wrong');
INSERT INTO research_candle VALUES
 ('BTCUSD','5m',to_timestamp({a.WARM})),
 ('FUNDING:XAUTUSD','1h',to_timestamp({a.WARM})),
 ('BTCUSD','1h',to_timestamp({a.WARM})),
 ('BTCUSD','5m',to_timestamp({a.WARM-300})),

 ('BTCUSD','5m',current_timestamp),
 ('BTCUSD','5m',to_timestamp({a.LAST})),
 ('FUNDING:BTCUSD','1h',to_timestamp({a.CUTOFF}));
""", text=True, check=True)
lines = a.snapshot()
assert sorted(x.split('|')[0] for x in lines[1:]) == ['BTCUSD','FUNDING:XAUTUSD']
a.report(lines)
print('Timestamp-only research query verified')
PY
