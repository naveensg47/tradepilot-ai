# ADR-0040: Trading-terminal chart and a scannable Autopilot page

**Status:** Accepted (2026-12-11)

## Context
Naveen trades from TradingView charts and asked for the charts and the UI to be improved
(2026-12-11). The instrument chart (ADR-0017) already used TradingView Lightweight Charts, but:

- it fitted 300 candles into view, so candles were thin and hard to read;
- it opened on 1h, while the autopilot works on 15m;
- there was no price readout under the pointer (TradingView's O/H/L/C legend);
- decision markers carried text labels that piled on top of each other;
- the key levels the AI reads (ADR-0035) and its waiting trades (ADR-0039) were not on the chart.

The Autopilot page was one long column, and "Calls and results" (ADR-0036) was a wall of
sentences.

## Decision
**Chart** (`CandleChart`, `InstrumentDetailPage`):
- Load 500 candles but open zoomed in on the newest 120; older ones are a scroll away.
- Open on 15m and remember the last timeframe in localStorage (`useChartTimeframe`).
- O/H/L/C and change legend at the top left for the candle under the pointer (newest when away),
  coloured by the candle's direction. A decision's text shows there too, so markers are bare arrows.
- Free (non-magnet) dashed crosshair; taller chart (62% of the window height, 26-44 rem).
- One `ChartLevel` list for every horizontal line, with a `kind` that sets the style:
  entry (solid blue), stop/targets (dashed red/green), key levels (dotted grey), waiting trades
  (long-dashed green for a buy, red for a sell). A line can carry a `note`; resting the pointer
  within 6 px of it shows the note in a small card.
- Key levels come from the newest decision's `priceAction` (nearest 3 above and below, one line per
  price); waiting trades from `GET /api/v1/insights/ready-trades`, polled every 30 s and also
  listed under the chart. A 404 (backend without ADR-0039) means "none".
- Layer switches are chips in the chart's header (EMA 20/50/200, key levels, waiting trades,
  latest signal, skipped candles, volume).

**Autopilot page**: status and today's limits in the top row; "Calls and results" as four big
numbers (win rate, net points, calls, TP1/TP2/TP3 hits), a per-market table, and one row per call
with a green Buy or red Sell badge, levels in a monospace line, points kept and "3 h ago"; then
signals beside "Where trades go" and "Why no trades".

**Shell**: sticky top bar and page list; dark native controls (`color-scheme: dark`).

## Alternatives considered
- **TradingView's full Charting Library or the free widget.** The library needs a licence
  application and is closed source; the widget cannot show our own levels, trades or markers. We
  keep Lightweight Charts (open source, ADR-0017).
- **Compute key levels in the browser from candles.** The backend already stores the exact levels
  the AI read with each decision; drawing those keeps the chart and the AI's reasoning in step.
- **Custom canvas plug-in for hover on lines.** Lightweight Charts' crosshair event plus
  `priceToCoordinate` is enough to find the nearest line, with no extra drawing code.
- **Keep text on decision markers.** Labels overlap as soon as several decisions sit close
  together; the legend shows the same text for the hovered candle without clutter.

## Consequences
- The page makes two more requests (newest decision detail, ready trades). The detail is cached
  per decision id; ready trades are small.
- A chart with many levels close together can still be busy; each layer can be switched off.
- Tests mock the chart component, so chart drawing is checked by screenshots, while the line maths
  (`chartLevels.ts`) and the timeframe memory have unit tests.
