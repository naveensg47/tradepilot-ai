# Phase 1 learning guide: the first web UI

The backend side of Phase 1 is in [phase-1.md](phase-1.md). This note covers `frontend/`: a React
app that shows live Delta prices. Stack and alternatives: [ADR-0012](../adr/0012-frontend-stack.md).

## 1. What got built, in the order to read it

| Step | Where (under `frontend/`) | What to look at |
|---|---|---|
| 1 | `package.json`, `vite.config.ts`, `tsconfig.app.json` | Scripts, the `/api` dev proxy, test setup, strict TypeScript |
| 2 | `src/api/types.ts`, `src/api/marketApi.ts` | Types that mirror the backend's JSON; a tiny typed `fetch` wrapper |
| 3 | `src/lib/priceBook.ts`, `src/lib/instruments.ts` | Pure state updates: direction, change counter, chart history; display names (Bitcoin, Gold) for symbols |
| 4 | `src/hooks/useLivePrices.ts` | REST snapshot (TanStack Query) + live stream (`EventSource`) |
| 5 | `src/components/*.tsx`, `src/App.tsx` | Presentational components and the page |
| 6 | `*.test.ts(x)` next to each file | How each layer is tested |

## 2. How a price reaches the screen
```
backend /api/v1/market/tickers ──(TanStack Query, once)──┐
backend /api/v1/market/stream  ──(EventSource, live)─────┤
                                                         ▼
                         useLivePrices: dispatch({type:'snapshot'|'tick'})
                                                         ▼
                         bookReducer -> applyTicker (pure, returns a new object)
                                                         ▼
                 App -> PriceCard (flash, colour)   PriceChart (Lightweight Charts)
```

## 3. Concepts and patterns used (and why)

**Components vs hooks vs pure functions.** Components only render. The hook owns side effects
(network). `lib/` holds pure functions that do the thinking. Pure functions are the easiest code to
test and reason about, so as much logic as possible lives there.

**Immutable updates.** `applyTicker` returns a new book instead of changing the old one. React
compares references to decide what to re-render; mutation would make updates invisible.

**`useReducer`.** One function describes every state transition (`snapshot`, `tick`). Same idea as
Redux, without the library.

**Server state vs live state.** TanStack Query is built for request/response data (caching,
retries, refetching). A push stream is different, so ticks go into the reducer. When the stream is
down, the query switches to polling every 10 s: graceful degradation.

**Effects and cleanup.** `useEffect` opens the `EventSource` and returns `source.close()`. In
development React's `StrictMode` mounts twice on purpose to prove cleanup works.

**Wrapping an imperative library.** Lightweight Charts is not React. `PriceChart` creates it once in
an effect, keeps it in a `ref`, and only pushes data on later renders.

**Dependency injection in the frontend.** `useLivePrices(createEventSource)` takes a factory, so the
test passes a `FakeEventSource` and controls exactly when the stream opens, fails or emits.

**Exact decimals.** The backend sends `"67000.10"`; `formatPrice` adds separators to the text
without converting to a float. Numbers are used only for the chart and the up/down comparison.

**Accessibility basics.** Cards are real `<button>`s with `aria-pressed`; the badge has
`role="status"` so screen readers announce feed changes.

## 4. Testing strategy

| Test | Teaches |
|---|---|
| `lib/priceBook.test.ts` | Direction, change counting, immutability, chart time ordering, history cap |
| `lib/format.test.ts` | Exact formatting, float-safe spread, relative times |
| `lib/feedStatus.test.ts` | Badge wording for every combined state |
| `components/PriceCard.test.tsx` | Rendering, colour + flash classes, stale badge, click handling (Testing Library: query by role/text like a user) |
| `hooks/useLivePrices.test.tsx` | Mocked `fetch` + fake `EventSource`: snapshot, then live ticks and status, error state, cleanup |

## 5. Run and explore it

1. Start the backend first (see [phase-1.md](phase-1.md), section 5).
2. In VS Code open the `frontend` folder, accept the recommended extensions, then in the terminal:
   ```bash
   npm install
   npm run dev
   ```
3. Open http://localhost:5173. The badge should say **Live** and prices should flash.
4. Browser DevTools > **Network**, filter `stream`: click it and open **EventStream** to watch every
   `ticker` and `status` event arrive.
5. `npm run test:watch` keeps tests running while you edit.

### Exercises to cement it
1. Stop the backend: the badge turns red ("Backend unreachable"). Start it again and watch the
   browser reconnect by itself.
2. Add a "24h change %" line to `PriceCard` (hint: the backend would need to send `open`; trace the
   change from `DeltaTickerDto` all the way to `types.ts`).
3. Write a test in `priceBook.test.ts` for a ticker whose `lastPrice` is not a number.
4. Make the chart show `markPrice` instead of `lastPrice`, and decide which one a trader wants.
