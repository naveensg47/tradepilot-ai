# Learning guide: keeping two charts in step

Decisions and alternatives: [ADR-0126](../adr/0126-charts-side-by-side.md).

## 1. What to read, in order

| Step | Where (under `frontend/src/`) | What to look at |
|---|---|---|
| 1 | `lib/chartSync.ts` (+ test) | The group: who leads, and how a move is passed on |
| 2 | `components/CandleChart.tsx` | `followGroup`: connecting the real chart to the group |
| 3 | `hooks/useChartOverlays.ts` | Everything drawn over the candles, from five queries |
| 4 | `components/ChartPane.tsx`, `pages/SideBySidePage.tsx` | Putting it on the screen |

## 2. Concepts

**Mediator pattern.** The charts do not know each other. Each one tells the group what happened and the
group tells the rest. A third chart needs no new code.

**Feedback loops.** Chart A moves B, B reports that it moved, and moves A again. Two rules stop this:
only the chart under the pointer may lead, and a move that changes nothing is not passed on.

**A small interface makes it testable.** `SyncedChart` has four methods. The test uses plain objects, so
no canvas is needed.

**Check what a library does not tell you.** Moving a crosshair from code sends an event, but removing it
from code sends none. The second chart kept showing an old candle's prices until a browser test showed
it.

## 3. Try it

1. In `ChartSync.followersOf`, drop the check for the leader. Which test fails, and why?
2. Add a third followed instrument on the backend and open the page.
3. Move `InstrumentDetailPage` to `useChartOverlays`. What does the hook still miss?

## Running trades on every chart (ADR-0159)

- **A limit is not a filter.** "The newest 20 trades, then keep the running ones" works until 20 newer
  rows exist. Ask the server for what you mean (`fetchRunningTrades`), then no row count matters.
- **One hook, three pages.** `hooks/useLiveTrades.ts` holds the query, the "too old to show" rule and
  the result now. Pages that copy such rules drift apart; the Markets page had none of them.
- **Fast and slow data apart.** Lines are drawn by the chart library and change when a trade changes
  (`useMemo` keeps the list the same between refreshes). The result changes with every price, so
  React draws it as HTML on top.
- **Try it:** in `components/offViewLevels.ts`, drag the chart up and down and watch a line's name
  appear at the bottom left when the line leaves the view.
