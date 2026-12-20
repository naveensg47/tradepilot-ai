#!/bin/sh
# No writes to the database or persistent state. Redirect stdout privately if needed.
set -eu
cd "$(dirname "$0")"
: "${PAPER_ACCOUNT:?Set PAPER_ACCOUNT}" "${PAPER_START:?Set PAPER_START}" "${PAPER_SYMBOL:?Set PAPER_SYMBOL}" "${PAPER_COST:?Set PAPER_COST}"
case "$PAPER_COST" in *[!0-9.]*|.*|*.*.*|*.) echo 'Expected nonnegative decimal cost' >&2; exit 2;; esac
case "${1:-once}" in once|watch) ;; *) exit 2;; esac
while :; do
  psql -X -w -q -P pager=off -v ON_ERROR_STOP=1 \
    -v since="$PAPER_START" -v symbol="$PAPER_SYMBOL" -v cost="$PAPER_COST" -f snapshot.sql
  [ "${1:-once}" = watch ] || break
  sleep 300
done
