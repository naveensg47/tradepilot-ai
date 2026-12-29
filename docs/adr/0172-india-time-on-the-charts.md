# ADR-0172: India time on the charts

**Status:** Accepted (2026-12-29).

## Context
Lists, reports and Telegram write India time, but the charts wrote UTC: a trade entered at 20:36 sat at
15:06 on the chart next to it. The chart library has no time zone setting.

## Decision
Times are moved ahead by India's fixed offset (5 h 30 min) when they are given to a chart, and moved
back when a chart reports one (hover, click, charts that move together). Two functions in
`lib/chartTime.ts` do this, and nothing else in the app sees a moved time.

## Alternatives considered
- **Only formatting the labels in India time.** Smaller, but the library would still start each day
  at midnight UTC, so the date would stand at 05:30.
- **The time zone of the browser.** Right while travelling, but the app's days, limits and reports are
  India's, and the chart would disagree with them again.

## Consequences
- 1h and 4h candles start at half past (05:30, 09:30), because Delta aligns them to UTC. A daily
  candle runs from 05:30 to 05:30 and carries the date it starts on.
- A new chart or chart plug-in must use the same two functions.
