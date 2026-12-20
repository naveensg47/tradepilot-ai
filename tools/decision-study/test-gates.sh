#!/bin/sh
set -eu
cd "$(dirname "$0")"
tmp=$(mktemp -d /tmp/tradepilot-study.XXXXXXXX)
trap 'pg_ctl -D "$tmp/db" -m fast -w stop >/dev/null 2>&1 || true; rm -rf "$tmp"' EXIT
initdb -D "$tmp/db" -A trust --locale=C -E UTF8 >/dev/null
pg_ctl -D "$tmp/db" -o "-c listen_addresses='' -k $tmp" -l "$tmp/log" -w start >/dev/null
psql -XqAt -h "$tmp" -d postgres -v ON_ERROR_STOP=1 \
 -v account=00000000-0000-0000-0000-000000000001 \
 -v since=2026-01-01 -v until=2026-01-02 -f fixture.sql >"$tmp/results"
cut -d'|' -f3-5,8-10 "$tmp/results" | LC_ALL=C sort >"$tmp/actual"
diff -u - "$tmp/actual" <<'EXPECTED'
DIRECT|ALLOWED_NO_TRADE_RECORD||1|1|500
DIRECT|ANALYSIS_NO_DATA||1|1|500
DIRECT|ENTRY_RECORDED||1|1|500
DIRECT|NO_ACCOUNT_CHECK||1|1|500
DIRECT|NO_RECORDED_ENTRY||1|1|500
PLAN|PLAN_CHASED||1|1|500
PLAN|PLAN_WAITING||1|1|500
PLAN|RISK_VETO|A,B|1|1|500
EXPECTED
psql -XqAt -h "$tmp" -d postgres -v ON_ERROR_STOP=1 -v symbol=X -v cost=0.5 \
 -v since=2026-01-01 -v until=2026-01-02 -f judgment-fixture.sql >"$tmp/pairs"
diff -u - "$tmp/pairs" <<'EXPECTED'
X|fixture|p1|0.5|AGREE|1|1.500000|1.500000|0.000000
X|fixture|p1|0.5|CENSORED|1|||
X|fixture|p1|0.5|DECLINE|1|1.500000|0.000000|-1.500000
X|fixture|p1|0.5|INCOMPLETE_HISTORY|1|||
X|fixture|p1|0.5|INVALID_TIME|1|||
X|fixture|p1|0.5|INVALID_VERDICT|1|||
X|fixture|p1|0.5|NO_SWEEP|1|||
X|fixture|p1|0.5|OPPOSE|1|-2.500000|1.500000|4.000000
EXPECTED
psql -XqAt -h "$tmp" -d postgres -v ON_ERROR_STOP=1 -v symbol=X -v cost=0.5 \
 -v since=2026-01-01 -v until=2026-01-02 -v conviction_report=true \
 -f judgment-fixture.sql >"$tmp/ratings"
diff -u - "$tmp/ratings" <<'EXPECTED'
X|fixture|p1|0.5|2|1|1|0|1|1.500000|1.000000
X|fixture|p1|0.5|5|3|2|1|1|-0.500000|0.500000
X|fixture|p1|0.5||2|0|2|0||
EXPECTED
psql -XqAt -h "$tmp" -d postgres -v ON_ERROR_STOP=1 -v symbol=X -v cost=0.5 \
 -v since=2026-01-01 -v until=2026-01-02 -v intervention_report=true \
 -f judgment-fixture.sql >"$tmp/interventions"
grep -Fqx 'X|fixture|p1|0.5|ALL|8|4|1|2|0.125000|0.375000|0.125000|0.000000' "$tmp/interventions"
grep -Fqx 'X|fixture|p1|0.5|AI_ONLY|1|1|0|1|0.000000|0.000000|-2.500000|-2.500000' "$tmp/interventions"
psql -Xq --csv -h "$tmp" -d postgres -v ON_ERROR_STOP=1 -v symbol=X -v cost=0.5 \
 -v since=2026-01-01 -v until=2026-01-02 -v role_paths=true \
 -f judgment-fixture.sql >"$tmp/paths"
python3 -B roles.py <"$tmp/paths" >"$tmp/summary"
python3 - "$tmp/summary" <<'PY'
import json, sys
with open(sys.argv[1]) as f:
    s = json.load(f)
assert s["coverage"] == dict(scored=4, excluded=4, fallback=2, unfilled=1, no_setup=1), s
assert s["fills"] == dict(technical=3, ai=3, veto=1, advisory=2), s
assert s["mean_points"] == dict(technical="0.125000", ai="0.125000", veto="0.375000", advisory="-0.250000"), s
PY

psql -XqAt -h "$tmp" -d postgres -v ON_ERROR_STOP=1 -v symbol=X \
 -v since=2026-01-01 -v until=2026-01-02 -f call-fixture.sql >"$tmp/audit"
grep -Fqx 'X|20|3|1|1|1|1|0|15|300' "$tmp/audit"
