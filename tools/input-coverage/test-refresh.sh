#!/bin/sh
# Synthetic insert-only test in a disposable database.
set -eu
cd "$(dirname "$0")"
tmp=$(mktemp -d /tmp/m-repair.XXXXXXXX)
trap 'pg_ctl -D "$tmp/db" -m fast -w stop >/dev/null 2>&1 || true; rm -rf "$tmp"' EXIT
initdb -D "$tmp/db" -U audit -A trust --locale=C -E UTF8 >/dev/null
pg_ctl -D "$tmp/db" -o "-c listen_addresses='' -k $tmp" -l "$tmp/log" -w start >/dev/null
export PGHOST="$tmp" PGUSER=audit PGDATABASE=postgres
python3 -B - <<'PY'
import refresh as r
r.sql("""CREATE TABLE research_candle(symbol text,timeframe text,open_time timestamptz,
open numeric,high numeric,low numeric,close numeric,volume numeric,source text,
PRIMARY KEY(symbol,timeframe,open_time));""")
now=int(r.sql("SELECT floor(extract(epoch FROM current_timestamp))::bigint")[0])
r.WARM=now//3600*3600-7200
r.sql(f"""INSERT INTO research_candle VALUES
('BTCUSD','5m',to_timestamp({r.WARM}),8,8,8,8,0,'other'),
('BTCUSD','5m',to_timestamp({r.WARM+600}),9,9,9,9,0,'{r.SOURCE}');""")
def fake(key,start,stop):
    return [dict(time=t,open=1,high=1,low=1,close=1) for t in range(start,stop+1,r.SERIES[key])]
assert not r.run(True,fake)
_,p,f=r.snapshot()
assert f['BTCUSD','5m']=={r.WARM}
assert r.WARM+300 in p['BTCUSD','5m']
assert r.sql('select max(close) from research_candle')==['9']
assert r.insert({('BTCUSD','5m'):{r.WARM:(2,2,2,2,0),r.WARM+600:(2,2,2,2,0),
    now+7200:(1,1,1,1,0)}})==0
assert r.sql("select count(*) from research_candle where open_time>=current_timestamp")==['0']
PY
