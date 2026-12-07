# Phase 2a learning guide: app shell, sign-in, charts and AI Insights

The backend side of Phase 2a is in [phase-2.md](phase-2.md). This note covers `frontend/`. Phase 1
was one page. Phase 2a turns it into an app with routes and a signed-in session, a TradingView-style
chart, and a page that explains every AI decision.

Decisions and their alternatives:
- [ADR-0011](../adr/0011-ui-app-shell-and-routes.md): the app shell and routes.
- [ADR-0017](../adr/0017-tradingview-style-chart.md): the chart. It compares our build with the TradingView embed widget and the Advanced Charts library.
- [ADR-0018](../adr/0018-browser-session-handling.md): where the tokens live.

## 1. What got built, in the order to read it

| Step | Where (under `frontend/src/`) | What to look at |
|---|---|---|
| 1 | `lib/format.ts` | `formatPriceToTick`: why 46,460.57075073 now shows as 46,460.5 |
| 2 | `lib/candles.ts` | Pure candle maths: `toBars`, `bucketStart`, `applyTick` (live price into the newest candle), `ema`, `isLiveUpdate` |
| 3 | `lib/decisions.ts` | Turning decisions into plain-words labels, chart markers and price lines |
| 4 | `auth/session.ts` | Where tokens live, refreshing early, single-flight refresh |
| 5 | `api/http.ts` | One place that adds the token, retries once after a 401 and signs out when the session has gone |
| 6 | `auth/AuthProvider.tsx`, `auth/RequireAuth.tsx`, `pages/LoginPage.tsx` | React context for the user; the protected-route guard; returning to the page you asked for |
| 7 | `App.tsx`, `components/AppShell.tsx` | Routes, nested layouts, `<Outlet>`, lazy-loaded pages |
| 8 | `hooks/LivePricesProvider.tsx` | One price stream for the whole app, shared through context |
| 9 | `hooks/useChartBars.ts`, `components/CandleChart.tsx` | History plus live ticks; wrapping an imperative chart library |
| 10 | `pages/InstrumentDetailPage.tsx` | Timeframes, EMA and volume toggles, decision markers, signal levels, funding and OI |
| 11 | `pages/InsightsPage.tsx`, `pages/DecisionDetailPanel.tsx` | List and detail as nested routes; everything the AI saw and said |

## 2. How a request finds its token
```
page -> useQuery(fetchDecisions) -> getAuthJson('/api/v1/insights/decisions')
          http.requestJson
            ├─ session.accessToken()      in memory and not expiring in 30 s? use it
            │                             else session.refresh()  (shared by every caller)
            ├─ fetch with Authorization: Bearer <token>
            └─ 401? -> session.refresh() once -> retry
                       still 401 -> session.clear() -> AuthProvider: signedOut
                                                    -> RequireAuth: <Navigate to="/login">
```

## 3. How a chart gets its candles
```
GET /api/v1/market/candles/BTCUSD?timeframe=1h   (TanStack Query, reloaded every minute)
        │ toBars (strings -> numbers)
        ▼
useChartBars state ◄── every live tick: applyTick (stretch the newest candle or open the next)
        │
        ▼
CandleChart: isLiveUpdate? series.update(last bar) : series.setData(all bars)
             + EMA lines, volume pane, decision markers, entry/stop/target price lines
```

## 4. Concepts and patterns used (and why)

**Client-side routing.** Each page has a real URL (`/insights/41`). React Router swaps components
without reloading the page. The Back button, bookmarks and links from alerts all work. Nested
routes share a layout: `AppShell` renders the header and sidebar once, and an `<Outlet>` shows the
current page. AI Insights uses the same idea again: the list stays and the detail changes.

**Protected routes.** `RequireAuth` wraps the shell. When signed out it redirects to `/login` and
passes the original location in router state, so sign-in can send you back. The backend still
checks every request. The guard is for the user's convenience, not for security.

**Access and refresh tokens.** A short-lived access token limits the damage if it leaks. A
long-lived, single-use refresh token avoids typing a password every 15 minutes. The two are kept in
different places on purpose (ADR-0018).

**Single-flight.** When three requests find the token expired, they await the same promise
(`this.inFlight ??= ...`). This avoids wasted calls. Here it also matters for correctness, because
the server treats a reused refresh token as theft.

**React context for app-wide state.** The signed-in user and the live prices are needed on every
page. Context hands them down without passing props through every component. A context's file
holds only the context, so Vite's fast refresh keeps working (that was the lint warning).

**Deriving state during render.** `useChartBars` adjusts its state *while rendering* when its
inputs change (new history, a new tick). It does not use an effect for this. This avoids an extra
render and the "setState in effect" pitfall
([React docs: adjusting state when a prop changes](https://react.dev/learn/you-might-not-need-an-effect#adjusting-some-state-when-a-prop-changes)).

**Wrapping an imperative library, efficiently.** Lightweight Charts is not React. The chart is
created once in an effect. Each later effect changes only its own part (data, EMAs, markers,
lines). A live tick changes one bar, so `series.update(bar)` is used instead of redrawing 300
candles. `applyTick` keeps older bar objects untouched, so a simple identity check can tell the
two cases apart.

**Code splitting.** `React.lazy(() => import('./pages/MarketsPage'))` puts each page in its own file
that downloads on first visit. The chart library is the biggest dependency, so the sign-in page
loads without it. `npm run build` lists the chunks.

**Display maths vs trading maths.** The browser uses floats for drawing and display: candles, EMA,
and rounding to the tick. Every number that matters for a trade (levels, size) is computed in Java
`BigDecimal` and arrives as an exact string.

**Polling before push.** Decisions happen once an hour, so refetching every minute is simple and
fresh enough. Decision events over SSE come with the Autopilot page (Phase 2c).

## 5. Testing strategy

| Test | Kind | Teaches |
|---|---|---|
| `lib/format.test.ts`, `lib/candles.test.ts`, `lib/decisions.test.ts` | Unit | Tick rounding, live candle folding, EMA seeding, which redraw the chart needs, markers on other timeframes |
| `auth/session.test.ts` | Unit with an in-memory storage and a fake clock | Early refresh, one call for parallel callers, resume after reload, sign-out on refusal, keep the session on network errors |
| `api/http.test.ts` | Unit with a stubbed `fetch` | Bearer header, refresh-and-retry, sign-out, error statuses |
| `App.test.tsx` | Integration: real router, real auth, real pages; `fetch` answered from fixtures; the chart and the price stream replaced by fakes (jsdom has no canvas or EventSource) | Sign in and return to the page asked for, the failure message, a decision explained, Instrument detail, tick-rounded cards |

## 6. Run and explore it

1. Start the backend as in [phase-2.md](phase-2.md). The `local` profile allows sign-up. Create
   your account once:
   ```bash
   curl -X POST localhost:8080/api/v1/auth/signup -H 'Content-Type: application/json' \
     -d '{"email":"you@example.com","password":"at least 12 characters"}'
   ```
2. `cd frontend && npm install && npm run dev`, then open http://localhost:5173. You land on
   `/login`, and after sign-in you return to the page you asked for.
3. Open **Markets**. Prices now round to the tick, and the chart opens with the last 24 hours of
   5-minute candles. Choose **Open chart →** for Instrument detail.
4. On Instrument detail, switch timeframes, toggle EMA 200 and "Skipped candles", and hover a
   marker. Open **AI Insights** and select a decision.
5. In DevTools: **Application › Local storage** shows only `tradepilot.refreshToken`. The
   **Network** tab shows a `refresh` call about every 15 minutes. Delete the refresh token and
   reload the page: you are back at `/login`.

### Exercises
1. Add an RSI 14 pane under volume: a `LineSeries` in pane 2, computed in `lib/candles.ts` with a
   test. Compare your value with `rsi14` on a decision in AI Insights.
2. Make the Markets cards link to Instrument detail. A link inside a `<button>` is invalid HTML, so
   how would you restructure the card?
3. In `session.test.ts`, prove that a refresh started by one caller is reused by a caller that
   arrives while it is still running.
4. Why does `applyTick` open a new candle at the previous close instead of the first tick's price?
   What does the one-minute history reload fix?

## 7. Writing the UI for everyday traders

[ADR-0020](../adr/0020-plain-language-insights.md). AI Insights now has two layers: what a
beginner needs to act, and a "Details for learning" fold with everything technical.

| Where | What to look at |
|---|---|
| `lib/decisions.ts` | `plainHeadline`, `plainResult`, `SKIP_LABELS`, `assetName`, `confidenceLabel`: every plain sentence, as pure functions with tests |
| `components/DecisionPill.tsx` | Green Buy, red Sell, grey No trade: colour tells the story before any word is read |
| `pages/InsightsPage.tsx` | Card = asset + pill, the plan in one line, the AI's sentence, the result in money |
| `pages/DecisionDetailPanel.tsx` | `DecisionView` (plain) vs `TechnicalDetails` (inside a native `<details>`) |

**Progressive disclosure.** Show the few things everyone needs, and let the curious open the
rest. A native `<details>`/`<summary>` element does this with no state, no JavaScript and full
keyboard and screen-reader support.

**Words live in one place.** Every user-facing phrase is a pure function or a table in
`lib/decisions.ts`, not inline in JSX. The tests read like a style guide, and changing a phrase
touches one file.

**Money beats ratios for beginners.** "-1R" is precise but needs a lesson. "Lost $49.80" needs
none. The backend sends both. The plain layer uses money, and Details keeps R for comparing
instruments.

**Code writes the numbers, AI writes the why.** The headline is built from stored prices, rounded
to the tick. The AI contributes only the sentence after it.

### Exercises
1. `plainResult` returns `{ text, tone }` instead of a JSX element. What does that buy you in tests?
2. Add a "Show plain view only" setting that hides the Details fold. Where would you keep it so it
   survives a reload?

## 8. What comes next
- 2b: Settings › Discipline and the kill switch in the top bar.
- 2c: the Autopilot page with decision events over SSE, and Positions & Orders.
