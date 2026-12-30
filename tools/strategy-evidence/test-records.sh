#!/bin/sh
# Run the actual strategy results query against an isolated, socket-only cluster.
set -eu
cd "$(dirname "$0")"
tmp=$(mktemp -d /tmp/j-record.XXXXXXXX)
trap 'pg_ctl -D "$tmp/db" -m fast -w stop >/dev/null 2>&1 || true; rm -rf "$tmp"' EXIT
initdb -D "$tmp/db" -U audit -A trust --locale=C -E UTF8 >/dev/null
pg_ctl -D "$tmp/db" -o "-c listen_addresses='' -k $tmp" -l "$tmp/log" -w start >/dev/null
python3 - "$tmp" <<'PY'
import re,subprocess,sys
from pathlib import Path
source=next(Path('../../backend/modules/signal/src/main').rglob('JdbcStrategyTrades.java')).read_text()
live=re.search(r'private static final String LIVE\s*=\s*"([^"]+)"',source)[1]
report=re.search(r'SELECT mine.id AS adopted_strategy_id,.*?ORDER BY mine.id',source,re.S)[0]
query=report.replace('%s',live).replace(':ids','1').replace(':venue',"'TESTNET'")
sql="""
CREATE TABLE adopted_strategy(id int,user_id text,symbol text,style text,candidate_id text,playbook_id text,regime text);
CREATE TABLE signal(analysis_run_id int, adopted_strategy_id int);
CREATE TABLE trade(decision_id int,user_id text,venue text,status text,pnl numeric);
INSERT INTO adopted_strategy VALUES
 (1,'a','BTCUSD','SCALP','c',null,null),(2,'a','BTCUSD','SCALP','c',null,null),
 (3,'b','BTCUSD','SCALP','c',null,null),(4,'a','BTCUSD','SCALP','c','book','TREND'),
 (5,'a','BTCUSD','SWING','c',null,null);
INSERT INTO signal SELECT id,id FROM adopted_strategy;
INSERT INTO trade VALUES
 (1,'a','TESTNET','OPEN',null),(1,'a','LIVE','CLOSED',90),
 (2,'a','TESTNET','CLOSED',4),(3,'b','TESTNET','CLOSED',50),
 (4,'a','TESTNET','CLOSED',60),(5,'a','TESTNET','CLOSED',70),
 (1,'b','TESTNET','CLOSED',99),(2,'b','TESTNET','OPEN',null);
"""
out=subprocess.check_output(['psql','-XqAt','-h',sys.argv[1],'-U','audit','-d','postgres',
                             '-v','ON_ERROR_STOP=1'],input=sql+query+';',text=True)
assert out.strip()=='1|1|1|1|4',out
print('Strategy owner, venue, style, playbook and previous adoption checks passed')
PY
