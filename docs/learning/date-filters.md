# Learning note: filtering lists by date (ADR-0117)

## Concepts

- **Half-open ranges.** A day is "from midnight, up to but not including the next midnight". With
  `>= from AND < to`, two neighbouring days never overlap and never leave a gap, and nobody has to
  write 23:59:59.999.
- **Instants below, calendar days above.** "Yesterday" depends on where you live; `2026-12-20T18:30Z`
  does not. The screen turns Indian days into instants once, and everything below works in instants.
- **Filter where the data is.** The browser only holds the newest page. Filtering that page would
  give a confident but wrong total for last Tuesday, so the range goes into the SQL.
- **State in the address.** A filter kept in the URL survives the Back button and can be bookmarked.
  One kept in `useState` is lost as soon as the page closes.

## Patterns

- `TimeRange` is a small **value object**: it checks itself when built, so no caller can pass a
  range that ends before it starts. `TimeRange.ANY` is a **null object**: no `if (range != null)`.
- The old `recent(user, limit)` is now a `default` method that calls the new one, so existing
  callers did not change.
- `useDateFilter` (state) and `DateFilterBar` (looks) are apart, so six lists share both.

## Explore

1. Open Trades, click Yesterday, and look at the request in the browser's Network tab.
2. In `dateFilter.test.ts`, find the test for 18:30 UTC. Why does the day change there?
3. In `JdbcTradeRepository.recent`, see why a running trade is returned whatever the range.
