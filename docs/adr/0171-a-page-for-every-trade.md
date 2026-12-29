# ADR-0171: A page for every trade, one click away

**Status:** Accepted (2026-12-29; asked for by Naveen).

## Context
Trades are shown on Home, the charts, Autopilot, Reports, the day replay and the Trades page.
Clicking one did nothing, or opened the list of all trades, or the AI's decision behind it. The list
also hides trades: it shows one Delta account, one date range and the newest 50.

## Decision
1. **Each trade has its own address, `/positions/:tradeId`.** It is read by its number, so filters,
   the account shown and its age do not matter.
2. **Running trade:** result now, stop and targets, a live chart with its lines, what happened so
   far, and the Close button. **Finished trade:** result, the day's chart with entry and exit, why it
   was taken, what the autopilot learned, what happened and the trader's note.
3. **The whole row opens it** (`useOpenOnClick`), and each row also holds a real link to it for the
   keyboard and screen readers. Buttons inside a row keep their own click.
4. **`tradePath(id)` is the only place that knows the address.**
5. **A waiting trade of the AI opens its chart.** No order exists yet, so there is no trade to open.

## Alternatives considered
- **Jump to the row on the Trades page.** Less code, but a trade that the filters leave out, or
  that is not among the newest 50, would not be there.
- **A panel over the current page.** Keeps the place, but has no address to reload or go back to.
- **Stretching the link over the row with CSS.** No script, but it hides the hints on the badges.

## Consequences
- The market name in the finished table opened the AI's decision, and on a running trade the chart.
  Both now open the trade, which links to the decision and, while it runs, the chart.
- The phone's panic page keeps plain lines on purpose: nothing there should lead away from the button.
- Uploaded own trades and backtest trades have no page; they are not orders of this app.
