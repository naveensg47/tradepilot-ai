# Learning guide: a trading-terminal chart and a scannable Autopilot page

This change is frontend only. It makes the instrument chart feel like TradingView (zoomed in, a
price legend, key levels, the AI's waiting trades explained on hover) and lays out the Autopilot
page so the important numbers come first.

Decisions and alternatives: [ADR-0040](../adr/0040-pro-chart-and-ui-layout.md).

## 1. What got built, in the order to read it

| Step | Where (under `frontend/src/`) | What to look at |
|---|---|---|
| 1 | `api/insightsTypes.ts`, `api/insightsApi.ts` | `PriceActionSnapshot`, `ReadyTrade`; `fetchReadyTrades` turns a 404 into "none" so the page works before the backend has the endpoint |
| 2 | `lib/candles.ts` | `ChartLevel.kind` now also has `key`, `readyLong`, `readyShort`, plus an optional `note` |
| 3 | `lib/chartLevels.ts` (+ test) | Pure functions: key levels and waiting trades become `ChartLevel`s with plain names and hover notes |
| 4 | `components/CandleChart.tsx` | `LEVEL_STYLE` (one style per kind), the crosshair handler (legend + line hover), opening zoomed in |
| 5 | `hooks/useChartTimeframe.ts` (+ test) | A tiny "remember in localStorage" hook with a safe fallback |
| 6 | `components/ReadyTradesPanel.tsx` | The list of waiting trades under the chart |
| 7 | `pages/InstrumentDetailPage.tsx` | How the layers are combined in one `levels` list; the chip toolbar |
| 8 | `components/ScorecardCard.tsx`, `lib/scorecard.ts` | Stat tiles, per-market table, call rows |
| 9 | `pages/AutopilotPage.tsx`, `components/AppShell.tsx`, `index.css` | Grid layout, sticky header, dark native controls |

## 2. Concepts

**Imperative library inside React.** Lightweight Charts draws on a canvas and has its own objects
(chart, series, price lines). React does not own them, so the component creates them once in an
effect, keeps them in refs, and each later effect updates only what changed. Hover state is the
exception: the crosshair callback calls `setHover`, and React draws the legend and the note as
normal HTML on top of the canvas (`absolute` inside a `relative` box).

**Refs for values read inside callbacks.** The crosshair callback is registered once, so it would
see the first `levels` forever (a "stale closure"). Writing the latest list to `levelsRef` in the
effect fixes that without re-registering the callback.

**Logical range vs time range.** `setVisibleLogicalRange({ from: n - 120, to: n + 4 })` works in
bar indexes, so "show the newest 120 candles plus a little space" is the same code for every
timeframe.

**Hit-testing a line.** `series.priceToCoordinate(price)` gives the line's y pixel; if the pointer
is within 6 px, that line is "hovered". The same idea is how drawing tools pick objects.

**One list, many layers.** Trade lines, key levels and waiting trades are all `ChartLevel`s. The
page decides which layers are on and concatenates them; the chart only knows how to draw a kind.
That is the Strategy idea in its simplest form: a lookup table (`LEVEL_STYLE`) instead of `if`s.

**Graceful degradation.** The waiting-trades endpoint arrives with a backend PR (ADR-0039). Until
then the client treats 404 as an empty list, so the frontend can merge first without errors.

## 3. How to explore

1. `cd frontend && npm run dev`, open a market, and hover the chart: the legend follows the pointer.
2. Rest the pointer on a dotted grey line: the note says what the level is.
3. Switch to 5m, reload the page: it opens on 5m (DevTools > Application > Local Storage >
   `tradepilot.chart.timeframe`).
4. In `CandleChart.tsx` change `visibleBars` default to 60 and watch the zoom change.
5. Run `npx vitest run src/lib/chartLevels.test.ts` and break `dedupe` to see the test fail.

## 7. Modern Autopilot page and the call replay (ADR-0049)

- **Show only what answers a question.** A chart on a "No trade" read answered nothing, so it is gone.
  On a buy/sell call the chart answers "what happened next?", so it is cut to that call's candles
  (`lib/callReplay.ts`, pure functions with tests) instead of "the newest 150".
- **Design tokens as utilities.** Tailwind v4's `@utility surface { @apply … }` in `index.css` gives
  one name to the card look, so every card changes together.
- **Accessible custom gauges.** The ring gauges are SVG circles with `stroke-dasharray`; the `<svg>`
  keeps `role="meter"` and `aria-valuenow`, so screen readers and tests still read the value.
