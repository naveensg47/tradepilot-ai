# 0117 · Date filters on every list of past activity

Accepted (2026-12-22). No migration.

## Context

The autopilot now takes 20 or more trades a day. Trades, AI Insights and the other lists showed only
the newest 50 to 200 rows with ages such as "37 h ago", so "what happened yesterday" could not be
answered, and an older day could not be reached at all.

## Decision

- **One filter everywhere.** `DateFilterBar` with `useDateFilter` offers Latest, Today, Yesterday,
  7 days, 30 days and Pick dates. It is on Trades, AI Insights, Autopilot (signals, and calls and
  results) and the Review desk (AI calls, trade journal, checks not taken).
- **The backend filters.** The lists take optional `from` (inclusive) and `to` (exclusive) instants,
  carried as a `TimeRange` down to the SQL. Filtering only the rows already loaded would silently
  miss everything older than the page.
- **A day is an Indian calendar day**, as in the day replay and the reports. The screen turns days
  into instants, so the API has no time zone in it.
- **A finished trade belongs to the day it ended**, as in Reports; one that never opened belongs to
  the day it was created. **Trades still running are always listed**, so a filter can never hide an
  open position.
- **The choice lives in the page address** (`?dates=yesterday`, `?dates=2026-12-20..2026-12-21`), so
  it survives opening a trade and going back.
- **A cut list says so.** The row caps stay (200 trades and checks, 500 reads); when a period
  reaches its cap, the screen says the list is partial.

## Alternatives

- *Filter in the browser only.* Rejected: wrong totals for any day older than the newest page.
- *Send dates and a zone to the API.* Rejected: every endpoint would repeat the zone maths.
- *Count a trade on the day it opened.* Rejected: its result would then disagree with Reports.
- *Paging instead of caps.* Left for later: a day fits in one page today.

## Consequences

- "Today" in Calls and results now means since midnight in India; it used to mean the last 24 hours.
- Reports, the day replay, missed opportunities and the go-live check keep their own period or day
  pickers. Exact dates in Reports would need the same range in its funnel and execution queries.
