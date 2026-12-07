# TradePilot AI - frontend

Web app for TradePilot AI: React 19, TypeScript, Vite, Tailwind CSS, TanStack Query and
TradingView Lightweight Charts. Open this folder in VS Code (accept the recommended extensions).

Phase 1 shows live Delta prices: one card per instrument (last price that flashes on change, mark,
bid/ask, spread, 24h volume, stale badge), a live chart, and a badge for the feed's health.

## Run it

Needs Node 22+ and the backend running on port 8080 (see the root README).

```bash
npm install        # once
npm run dev        # http://localhost:5173, /api is proxied to http://localhost:8080
```

Set `BACKEND_URL` to proxy elsewhere, for example `BACKEND_URL=http://localhost:9090 npm run dev`.

## Scripts

| Command                           | What it does                                            |
| --------------------------------- | ------------------------------------------------------- |
| `npm run dev`                     | Dev server with hot reload                              |
| `npm test` / `npm run test:watch` | Vitest unit and component tests (jsdom)                 |
| `npm run lint`                    | oxlint                                                  |
| `npm run format` / `format:check` | Prettier                                                |
| `npm run build`                   | Type check (`tsc -b`) and production build into `dist/` |
| `npm run check`                   | Everything CI runs                                      |

## Layout

```
src/api/        types mirroring the backend's JSON; http client (token refresh), auth, market, insights calls
src/auth/       session (tokens), AuthProvider, useAuth, RequireAuth (protected routes)
src/lib/        pure logic: price book, candles and EMA, decision labels and chart overlays, formatting
src/hooks/      live prices (shared by the shell), chart candles, instruments, clock
src/components/ AppShell, CandleChart, PriceCard, badges and panels
src/pages/      Login, Markets, Instrument detail, AI Insights (list + decision detail)
src/App.tsx     routes (React Router, ADR-0011)
```

Sign in with an account created through `POST /api/v1/auth/signup` (see `docs/api/` or the
learning guide).

Branches for frontend work: `frontend/<phase>-<topic>`. See [ADR-0006](../docs/adr/0006-git-workflow.md)
and the learning guides [phase-1-frontend.md](../docs/learning/phase-1-frontend.md) and
[phase-2-frontend.md](../docs/learning/phase-2-frontend.md).
