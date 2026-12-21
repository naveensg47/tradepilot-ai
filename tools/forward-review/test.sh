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

PGHOST="$tmp" PGDATABASE=postgres python3 -B - <<'PY'
import json
import subprocess
from review import fetch, evaluate
from test_selector import P, grid

rows = grid()
sql = """ALTER TABLE forward_evidence ADD snapshot jsonb, ADD outcome jsonb, ADD selection jsonb;
COPY forward_evidence(symbol, entry_at, snapshot, outcome, selection) FROM STDIN;
"""
from datetime import datetime, timezone
for s, o, pick in rows:
    at = datetime.fromtimestamp(s['entry'], timezone.utc).isoformat()
    sql += '\t'.join(['BTCUSD', at, *map(json.dumps, (s, o, pick))]) + '\n'
subprocess.run(['psql', '-Xq', '-v', 'ON_ERROR_STOP=1'], input=sql+'\\.\n', text=True, check=True)
samples = fetch('BTCUSD', P['start'], P['end'], True)
assert samples == [list(r) for r in rows]
assert evaluate(P, samples)['recommendation'] == 'OWNER_REVIEW'
assert fetch('BTCUSD', P['start'], P['start']+300) == [samples[0][:2]]
PY

PGHOST="$tmp" PGDATABASE=postgres python3 -B - <<'PY'
import subprocess
from availability import fetch, report
from test_selector import P
start=P['start']
sql=f"""
ALTER TABLE forward_evidence ADD captured_at timestamptz, ADD resolved_at timestamptz;
ALTER TABLE analysis_run ADD skip_reason text, ADD skip_detail text;
CREATE TABLE candle(symbol text,timeframe text,open_time timestamptz,open numeric,low numeric,high numeric,close numeric);
UPDATE forward_evidence SET resolved_at=entry_at+interval '1 hour', captured_at=entry_at-interval '1 minute';
INSERT INTO candle SELECT 'BTCUSD','5m',to_timestamp({start}+300*i),500,499,701,500 FROM generate_series(0,11) i;
"""
subprocess.run(['psql','-Xq','-v','ON_ERROR_STOP=1'],input=sql,text=True,check=True)
rows=fetch('BTCUSD',start,start+600,start+3600)
assert rows[0]['bars']==12 and rows[1]['bars']==11
assert rows[1]['outcome'] is None
result=report(rows,start,start+600)
assert result['coverage']['unresolved']==1
assert result['movement']['sweep']['net']==1
PY

PGHOST="$tmp" PGDATABASE=postgres python3 -B - <<'PY'
from availability import recovery
import subprocess

sql="""
ALTER TABLE analysis_run ADD ai_judgement jsonb;
INSERT INTO analysis_run(id,symbol,timeframe,decided_at,skip_reason,skip_detail,ai_judgement)
VALUES (2,'BTCUSD','5m',to_timestamp(300),'AI_UNAVAILABLE','AI_ERROR: Claude API error 400',NULL),
(3,'BTCUSD','5m',to_timestamp(310),NULL,NULL,'{"trade":true}'),
(4,'BTCUSD','5m',to_timestamp(320),'AI_UNAVAILABLE','AI_ERROR: Claude API error 400 (model)',NULL),
(5,'BTCUSD','5m',to_timestamp(330),NULL,NULL,'{"trade":false}'),
(6,'BTCUSD','5m',to_timestamp(340),'AI_UNAVAILABLE','AI_REQUEST_BLOCKED: fixture',NULL),
(7,'BTCUSD','5m',to_timestamp(600),NULL,NULL,'{"trade":true}');
"""
subprocess.run(['psql','-Xq','-v','ON_ERROR_STOP=1'],input=sql,text=True,check=True)
data=recovery('BTCUSD',600)
assert data==dict(last400Epoch=320,http400=2,locallyBlocked=1,subsequentUnavailable=1,
                  subsequentTradeVerdicts=0,subsequentDeclines=1,totalVerdicts=2)
assert recovery('XAUTUSD',600)['last400Epoch'] is None
PY
python3 -B -m unittest;git diff --check