# Learning guide: the Home dashboard

The goal is one screen that answers "how am I doing right now?" The rest of the app is still
there for the detail. Decisions and alternatives: [ADR-0042](../adr/0042-home-dashboard-and-navigation.md).

## 1. What to read, in order (under `frontend/src/`)

| Step | File | What to look at |
|---|---|---|
| 1 | `lib/money.ts` (+ test) | `formatSignedUsd`, `moneyTone` (one colour rule) and `livePnl` (points × contracts × contract value) |
| 2 | `pages/HomePage.tsx` | Five queries, then plain derived values (`active`, `pnls`, `openUsd`), then layout |
| 3 | `components/AppShell.tsx` | `NAV_ITEMS` now carries an SVG path per page; `end` on Home so it is not "active" on every page |
| 4 | `App.tsx` | `/` renders Home instead of redirecting to Markets |

## 2. Concepts

**Dashboard = composition, not new data.** Home reuses queries other pages already make
(`['autopilot','exchange']`, `['insights','scorecard',7]`). TanStack Query keys identify the data,
so going from Home to Autopilot shows cached numbers at once while a fresh copy loads.

**Derived state stays derived.** Live P&L is not stored anywhere. It is recomputed on each render
from the trade and the latest price, so it can never be out of date with the price shown beside it.

**Display maths vs money maths.** The browser uses floats for the live estimate. Real results
(fees, P&L after close) come from the backend, which uses BigDecimal. That split is the same rule
as for chart candles (ADR-0017).

**Information hierarchy.** The order is: big numbers first, then what is running now, then what
might happen (waiting trades), then what already happened (calls, closed trades). Each card has a
"→" link to its detail page, so Home never needs to show everything.

## 3. Explore
1. `npm run dev`, sign in, and you land on Home.
2. In `money.ts`, change `moneyTone` to return `text-sky-300` for gains and watch every page follow.
3. Run `npx vitest run src/lib/money.test.ts`.

## 4. Trades page (amendment 1)
- `lib/money.ts`: `closedSummary` (one pass over the list, with no state) and `closedPoints`
  (exit − entry, flipped for a sell).
- `pages/PositionsPage.tsx`: running trades are cards because they have actions (Close, plan).
  Finished trades are a table because you compare them column by column. A `Fragment` with a
  `key` lets one trade render two table rows, the row itself and its steps.

## 5. Morning report and target 2 (follow-up)
- `components/MorningReportCard.tsx` reads `GET /api/v1/insights/daily-review`. A 404 means "no
  report yet", and "Review now" calls `POST …/daily-review/run` (one AI call). `setQueryData` puts
  the answer in the cache, so the card updates without a second request.
- `lib/liveTrade.ts` draws Target 2 until it is hit. `SECURED` (target 2 reached, stop locked in
  profit) gets its own stop label and plan sentence. Backend: ADR-0041 smarter exits.

## 6. Thumbs up/down on AI calls (backend ADR-0046)
- `api/insightsApi.ts`: `fetchCallFeedback` (404 counts as none), `saveCallFeedback` (PUT) and
  `deleteCallFeedback`.
- `hooks/useCallFeedback.ts`: one shared query turned into a `Map` by decision id with `select`.
  Every view reads the same cache.
- `components/CallFeedbackButtons.tsx`: pressing the active thumb again removes the rating. After
  saving, `setQueryData` updates the shared list, so the Autopilot card, the Insights list (👍/👎
  mark) and the decision panel all change at once with no refetch. This is the same "write the
  server's answer into the cache" pattern as the morning report.
