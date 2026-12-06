# ADR-0012: Frontend stack and how it talks to the backend

**Status:** Accepted (Phase 1)

## Context
The TDD (ADR-4) asks for a basic web app in v1, starting with live prices. Naveen develops it in
VS Code, separately from the backend, and wants to learn a mainstream, job-relevant stack. Zero
spend: everything must be free and open source.

## Decision
- **React 19 + TypeScript + Vite** (scaffolded with `create-vite`). Vite gives instant dev reloads
  and a small production build; TypeScript catches API shape mistakes at compile time.
- **Tailwind CSS v4** for styling: utility classes next to the markup, no separate CSS architecture
  to design yet.
- **TanStack Query** for server data (first load, caching, retries, polling fallback).
  **`EventSource`** for the live stream (ADR-0008); stream updates go into a pure reducer
  (`lib/priceBook.ts`) so the logic is testable without React.
- **TradingView Lightweight Charts** for price charts: free, canvas-based, made for trading data.
- **Vite dev proxy** for `/api` to `localhost:8080`: one origin in the browser, so no CORS
  configuration in Spring and SSE passes straight through. Production will serve both behind
  one reverse proxy.
- **Vitest + Testing Library** for tests, **oxlint** (the current Vite template's linter) and
  **Prettier** for style. A separate GitHub Actions workflow runs `npm run check`.

## Alternatives
- *Next.js*: server rendering and routing we do not need for a logged-in dashboard; a second server
  runtime to deploy.
- *Redux Toolkit / Zustand*: a global store is unnecessary while one hook owns the live state.
- *Recharts / Chart.js*: general-purpose; Lightweight Charts handles time scales, crosshair and
  candlesticks (needed in Phase 2) out of the box.
- *CORS in Spring instead of a proxy*: works, but adds config that production does not need.
- *ESLint*: still fine; oxlint is what the template ships now and is much faster.

## Consequences
- Node 22+ is required locally and in CI.
- Prices stay decimal strings until display or charting, matching the backend's JSON.
