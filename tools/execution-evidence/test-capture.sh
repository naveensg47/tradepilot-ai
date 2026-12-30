#!/bin/sh
# Run the actual prepared insert and migration against an isolated, socket-only cluster.
set -eu
cd "$(dirname "$0")"
tmp=$(mktemp -d /tmp/i-capture.XXXXXXXX)
trap 'pg_ctl -D "$tmp/db" -m fast -w stop >/dev/null 2>&1 || true; rm -rf "$tmp"' EXIT
initdb -D "$tmp/db" -U audit -A trust --locale=C -E UTF8 >/dev/null
pg_ctl -D "$tmp/db" -o "-c listen_addresses='' -k $tmp" -l "$tmp/log" -w start >/dev/null
python3 - "$tmp" <<'PY'
from pathlib import Path
import subprocess,sys,re
def sql(text):
    return subprocess.check_output(['psql','-XqAt','-h',sys.argv[1],'-U','audit','-d','postgres',
                                    '-v','ON_ERROR_STOP=1'],input=text,text=True).strip()

backend=Path('../../backend')
source=next((backend/'modules/execution/src/main').rglob('QuoteRecorder.java')).read_text()
insert=re.search(r'INSERT INTO execution_quote.*?ON CONFLICT\(event_id\) DO NOTHING',source,re.S)[0]
args=dict(trade='1',type="'SENT'",at='to_timestamp(20)',symbol="'BTCUSD'",venue="'TESTNET'",
          observed='to_timestamp(20)',received='to_timestamp(19)',exchange='to_timestamp(18)',
          source="'BOOK'",bid='91',ask='92')
sql("""
CREATE TABLE trade (id bigint primary key, symbol text, venue text);
CREATE TABLE trade_event (id bigint primary key, trade_id bigint, event_type text, at timestamptz);
INSERT INTO trade VALUES(1,'BTCUSD','TESTNET');
INSERT INTO trade_event VALUES(10,1,'SENT',to_timestamp(20));
""" + (backend/'app/src/main/resources/db/migration/V85__execution_quotes.sql').read_text())
def attempt(**changes):
    values={**args,**changes}
    return sql(re.sub(r':([a-z]+)',lambda m:values[m[1]],insert)+'; SELECT count(*) FROM execution_quote;')
assert attempt(venue="'LIVE'")=='0'
assert attempt(symbol="'XAUTUSD'")=='0'
assert attempt(at='to_timestamp(21)')=='0'
assert attempt()=='1'
assert attempt(bid='90')=='1'
assert sql('SELECT bid FROM execution_quote')=='91'
sql('DELETE FROM trade_event;')
assert sql('SELECT count(*) FROM execution_quote')=='0'
sql("INSERT INTO trade_event SELECT i,1,'SENT',to_timestamp(20) FROM generate_series(1,2)i")
assert attempt()=='0'
print('V85, venue, symbol, timestamp, ambiguity, immutability and cascade passed')
PY
