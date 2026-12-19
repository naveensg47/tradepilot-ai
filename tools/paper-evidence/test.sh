#!/bin/sh
set -eu
cd "$(dirname "$0")"
tmp=$(mktemp -d /tmp/tradepilot-study.XXXXXXXX)
trap 'pg_ctl -D "$tmp/db" -m fast -w stop >/dev/null 2>&1 || true; rm -rf "$tmp"' EXIT
initdb -D "$tmp/db" -A trust --locale=C -E UTF8 >/dev/null
pg_ctl -D "$tmp/db" -o "-c listen_addresses='' -k $tmp" -l "$tmp/log" -w start >/dev/null
psql -XqAt -h "$tmp" -d postgres -v ON_ERROR_STOP=1 -v cost=1 -v symbol=X \
 -v account=00000000-0000-0000-0000-000000000001 \
 -v since=2001-01-01 -v until=2001-01-02 -f fixture.sql >"$tmp/results"
diff -u - "$tmp/results" <<'EXPECTED'
1|0|1|5|1|2|1|1|0.500000|0.260000|1.100000|1.400000
EXPECTED
# Exercise the actual reporting client against this disposable database only.
sed -e '/^SET LOCAL search_path/d' -e 's/CREATE TEMP TABLE/CREATE TABLE/g' \
    -e '/compare.sql/d' -e 's/ROLLBACK;/COMMIT;/' fixture.sql |
 psql -Xq -h "$tmp" -d postgres -v ON_ERROR_STOP=1 -v account=00000000-0000-0000-0000-000000000001
PGHOST="$tmp" PGDATABASE=postgres PAPER_ACCOUNT=00000000-0000-0000-0000-000000000001 \
 PAPER_SYMBOL=X PAPER_START=2001-01-01 PAPER_COST=1 sh watch.sh >"$tmp/report"
grep -q '0.260000' "$tmp/report"
grep -q '0.210000' "$tmp/report"
