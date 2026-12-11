# ADR-0041: Home dashboard, navigation order and one money format

**Status:** Accepted (2026-12-11)

## Context
Naveen (2026-12-11), after the autopilot took its first trades: "There is a lot of UI improvement
we need: arrange the pieces properly, make the app easy to access and easy to use, with clear
numbers and trades." The app opened on Markets. To see how the day was going he had to visit
Autopilot (limits, calls), Positions (trades) and Markets (prices) in turn. Each page also wrote
money its own way: "$46.20", "won $11.60", "+56 pts".

## Decision
- **Home (`/`)** answers "how am I doing right now?" on one screen:
  - four big numbers: today's result after fees (`meters.pnlToday`), the open trades' result at
    live prices, the Delta balance, and the AI's 7-day win rate with net points;
  - open trades with entry, live price, stop and take-profit, plus their live profit or loss in
    dollars and points;
  - the autopilot's state and today's limits as small meters;
  - the AI's waiting trades on every market, its latest calls, and recently closed trades.
  
  Every block links to its full page. Only existing endpoints are used; there are no backend
  changes.
- **Live profit or loss** is computed in the browser: points in the trade's favour × open
  contracts × the instrument's `contractValue`, before fees. It is display only. Real results stay
  the backend's numbers after fees.
- **Menu order** is by use: Home, Trades, Markets & charts, Autopilot, AI Insights, Strategies,
  Settings. Each entry has a small line icon. "Positions & Orders" is now called "Trades".
- **One money format** (`lib/money.ts`): dollars always carry a sign ("+$46.20", "−$12.00"). Green
  means up, red means down and grey means flat. Buy and Sell use the same green and red badge
  everywhere. Later pages adopt the same helpers as they are touched.

## Alternatives considered
- **A backend "dashboard" endpoint** that returns everything in one call. That means fewer
  requests, but it adds a new API to keep in step. The page already polls these endpoints
  elsewhere, and TanStack Query shares the cache, so the cost is small. It can be added later if
  the page gets slow.
- **Making Autopilot the home page.** That page explains why the autopilot does or does not
  trade, which is detail. Home is the summary.
- **Live P&L from Delta's position endpoint.** It would include Delta's own mark price and fees,
  but it is polled every 15-30 s. The live price stream is real time, which Naveen asked for.

## Consequences
- The live dollar figure is an estimate before fees. It is labelled "before fees" on the page.
- If an instrument's `contractValue` is missing, only points are shown.

## Amendment 1 (2026-12-11): Trades page
The Trades page (`/positions`) follows the same rules:
- Totals sit at the top: the result of closed trades after fees, won and lost, fees paid, and how many are running now.
- **Running now** comes next, with each trade's live result in $ and points.
- **Finished** trades follow as a table with when, market, entry, exit, points, result and how it ended. Each row has its steps on demand.
- Buy and Sell badges (`components/SideBadge.tsx`) are shared with Home and with Delta's positions.
- Prices are rounded to the instrument's tick.

Helpers: `closedSummary` and `closedPoints` in `lib/money.ts`.

## Amendment 2 (2026-12-11): small screens
Below 1024 px (Tailwind `lg`), the page list becomes a drawer opened by a menu button in the top
bar. It closes when a page is picked or the dimmed background is tapped, and it starts under the
top bar so the button stays reachable. On phones the top bar keeps only the menu button, the name
and "Stop everything". The TESTNET tag, autopilot pill and feed status return from `sm`/`md` up,
and Sign out moves into the drawer. Tables scroll sideways instead of wrapping numbers. Page
padding is smaller on phones. The kill switch is reachable on every screen size.
