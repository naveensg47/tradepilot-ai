#!/bin/sh
set -eu
unset PAPER_MIN_PAIRS PAPER_MIN_EXITS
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
export PGHOST="$tmp" PGDATABASE=postgres PAPER_ACCOUNT=00000000-0000-0000-0000-000000000001
export PAPER_SYMBOL=X PAPER_START=2001-01-01 PAPER_COST=1 PAPER_MIN_PAIRS=5 PAPER_MIN_EXITS=2
check_status() {
  sh watch.sh >"$tmp/status"
  test "$(grep -c "$1" "$tmp/status")" = 2 || { echo "Expected $1"; cat "$tmp/status"; exit 1; }
}
check_status INCOMPLETE
psql -Xq -v ON_ERROR_STOP=1 -c 'DELETE FROM signal WHERE id=4'
check_status UNRESOLVED
psql -Xq -v ON_ERROR_STOP=1 -c 'DELETE FROM signal WHERE id=6'
check_status NO_GAIN
(PAPER_MIN_PAIRS=6 check_status SPARSE)
(PAPER_MIN_EXITS=3 check_status SPARSE)
(PAPER_COST=0 check_status CHECK_COST)
psql -Xq -v ON_ERROR_STOP=1 -c 'UPDATE signal SET result_r=-1 WHERE id=2'
check_status REVIEW_ONLY
(PAPER_COST=5 check_status NONPOSITIVE)
psql -Xq -v ON_ERROR_STOP=1 -c "UPDATE signal SET closed_at='2001-01-01 03:45 UTC' WHERE id=2"
check_status WORSE_DRAWDOWN
