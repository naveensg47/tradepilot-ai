---
title: "TradePilot AI"
subtitle: "UI Sitemap, Navigation and Wireframes"
author: "Naveen (owner) · prepared with Claude"
date: "Version 1.1 · 7 December 2026"
---

# Document control

| Field | Value |
|---|---|
| Document | UI sitemap, navigation flows and page wireframes |
| Version | 1.1 (Markets built in Phase 1; pages re-planned for the autopilot, ADR-0014) |
| Owner | Naveen |
| Status | Draft for review |
| Companion documents | Architecture and HLD: `TradePilot-Architecture-HLD.docx`; Technical Design: `TradePilot-Technical-Design.docx`; decisions ADR-0011 (navigation) and ADR-0014 (autonomous trading) in `docs/adr/` |
| Sources | Text: `docs/design/src/ui-design.md`. Diagrams: `docs/design/diagrams/12-14*.mmd` (Mermaid; 15 and 16 are shared with the HLD). Wireframes: `docs/design/tools/make_wireframes.py` → `docs/design/wireframes/*.svg`. Regenerate everything with `docs/design/tools/build-docs.sh` |

**How to read this document.** Section 3 is the map of every page. Section 5 shows how a user moves between pages for the two journeys that matter most. Section 6 has one wireframe per page. Section 7 says which phase builds what, so the UI grows side by side with the backend.

**Legend.** In diagrams, dark blue boxes are built and dashed grey boxes are planned. On each wireframe, the badge in the top-right corner names the phase that builds the page: a filled badge means built, a dashed badge means planned. Yellow sticky notes describe behaviour a still picture cannot show.

**Phase numbers.** Phase 1 is built. Later phase numbers follow the HLD roadmap as re-sequenced on 7 December 2026 (ADR-0014): 2 signals and paper autopilot, 3 news, sentiment and backtesting, 4 users, alerts and approval mode, 5 journal, reports and go-live gate, 6 deployment and live trading. If that plan changes, the badges change with it.

# Purpose and scope

The web app is where a user signs in, sets their discipline limits, turns the autopilot on or off, watches what it decides and why (including every trade it skipped), follows the trades it manages, can stop everything with one kill switch, and sees results. Only one page exists today: the live price view from Phase 1. This document plans the rest so that each phase adds pages to a known structure instead of inventing navigation as it goes.

In scope: the list of pages and their routes, the app shell (top bar and sidebar), the main journeys, a low-fidelity wireframe per page, and the phase each page lands in. Out of scope: colours, fonts and final visual design (pages follow the Phase 1 dark theme when built), and component-level code (Technical Design document).

# UI principles

| Principle | What it means on screen |
|---|---|
| Safety is visible | A **TESTNET** (or **LIVE**) badge and the **kill switch** are always in the top bar. The discipline state (active, cooldown, locked) is shown wherever a trade can start. |
| Discipline over impulse | No screen offers a way around a limit. Loosening a limit shows as "pending until 00:00"; a vetoed trade shows the rule that stopped it. |
| Show the patience | Skipped and vetoed decisions are listed next to taken ones, so the user sees the system *not* trading, which is most of what discipline looks like. |
| One click to the market | Search in the top bar jumps to any instrument. Every price, position and signal links to its instrument. |
| Explain every decision | AI Insights shows the reasoning, the inputs, the levels and size (computed by code) and the discipline result for every decision, never only a verdict. |
| Live, and honest about it | Prices update over SSE. The feed status (browser to backend, backend to Delta) is always visible, and stale data is greyed rather than shown as current. |
| Same shell everywhere | After sign-in every page uses one layout: top bar, left sidebar, page title, content. A user learns the layout once. |
| Grows by phase | Each page appears only when its backend exists. A sidebar entry is hidden until its page is built, so the app never shows empty screens. |

# Sitemap

![UI sitemap with the phase each page lands in](../diagrams/12-ui-sitemap.png){width=100%}

## Page inventory

| Page (sidebar order) | Route | What the user does there | Main backend data | Phase |
|---|---|---|---|---|
| Sign in | `/login` | Sign in; lockout after repeated failures | `POST /api/v1/auth/login`, refresh token (built) | 2 |
| Sign up | `/signup` | Create an account | `POST /api/v1/auth/register` | 4 |
| Two-factor code | `/login/2fa` | Enter an authenticator code | 2FA verify endpoint | 4 |
| Dashboard | `/` | See balance, today's P&L, autopilot state, open positions, latest decisions, watchlist | account summary, positions, decisions, tickers | 4, grows each phase (until then `/` opens Autopilot) |
| Autopilot | `/autopilot` | See mode and discipline state, limits used today, managed trades and the decision feed; switch mode; kill switch | autopilot status, discipline state, managed trades, decisions (SSE) | 2 |
| Markets | `/markets` | Watch live prices of followed instruments | `/api/v1/market/tickers`, SSE `/stream` | **1 (built)** |
| Instrument detail | `/markets/:symbol` | Candle chart with decisions marked, order book, funding and open interest; news from Phase 3 | candles, order book, context | 2 |
| AI Insights | `/insights`, `/insights/:decisionId` | Read every decision (taken, skipped, vetoed) with reasoning, levels, size and discipline result; approve or reject in approval mode | decisions; approve / reject (Phase 4) | 2, approve mode 4 |
| Positions & Orders | `/positions` | Follow managed trades (stop now, plan state), close a position, read order history | positions, orders (reconciled with Delta) | 2 |
| Trade | `/trade?symbol=` | Place a manual order; it passes the same discipline layer as the autopilot | discipline pre-check, orders | 4 |
| Strategies & Backtest | `/strategies`, `/strategies/:id` | Strategy versions, backtest results, comparison with a rule-based baseline | strategy versions, backtest runs | 3 |
| Portfolio / Reports | `/reports` | P&L over time, performance scorecard, go-live readiness, trade journal with notes, CSV export | journal, P&L series, scorecard | 5 |
| Settings | `/settings/:tab` | Discipline limits, event calendar (admin), exchange connections, notifications, profile, security | discipline profile, pending changes, events, credentials | 2 (exchange keys and notifications 4) |

Routes are real URLs, so the browser Back button works, a page can be bookmarked, and a link in a Telegram alert can open the exact signal (`/insights/41`).

# Navigation model

## App shell

Every signed-in page shares one layout (see any wireframe in section 6):

| Area | Contents |
|---|---|
| Top bar | Product name (links to Dashboard) · instrument search · **kill switch** · **TESTNET / LIVE** badge · live status · notifications bell · user menu (profile, sign out) |
| Left sidebar | The nine pages in the order of the sitemap; the current page is highlighted. Feed status at the bottom. |
| Page header | Page title on the left; page actions (for example Buy / Sell, Export CSV) on the right |
| Content | The page itself |

## Rules

- **Signed-out users** reach only Sign up and Sign in. Any other URL sends them to `/login` and back to the URL they asked for after sign-in.
- **First run:** after the first sign-in the app opens Settings › Discipline, so limits are set before the autopilot can be switched on. The autopilot starts in Signals only mode.
- **Kill switch:** from any page, one click plus a confirmation dialog that names what will happen (cancel orders, close positions, lock until the next reset). Telegram gets the same command in Phase 4.
- **Cross-links:** Dashboard tiles open their page; any symbol opens Instrument detail; a taken decision links to its trade in Positions & Orders; history rows link back to the decision that started them; a veto links to the rule in Settings › Discipline.
- **Screen sizes:** desktop first (1280 px and wider). Below 1024 px the sidebar collapses to icons. A phone layout is not planned for v1; alerts reach the phone through Telegram.

# Key journeys

## First run: from sign-in to the autopilot trading on the testnet

The journey a new user takes once. The yellow gates are where the app stops the user: the Delta key must pass a live test call, and the autopilot only trades while the discipline state is active and the data is healthy.

![First-run journey](../diagrams/13-first-run-flow.png){width=100%}

## The autopilot loop

The core loop of the product, with no click from the user. At each candle close the AI judges the setup, code computes levels and size, the discipline layer decides, and the trade manager runs the trade to its exit. The two state diagrams below are what the Autopilot page shows live.

![Discipline states shown on the Autopilot page](../diagrams/15-discipline-states.png){width=100%}

![Plan state of a managed trade, shown in Managed trades and Positions & Orders](../diagrams/16-managed-trade-states.png){width=100%}

## Optional: approving each trade (Phase 4)

For users who want to keep a hand on every entry. The AI proposes, code computes the levels, the discipline layer and risk engine check again at the moment of approval with the live price, and only then is an order sent. After the fill, the trade manager takes over exactly as in autopilot mode.

![Approving or rejecting a signal](../diagrams/14-signal-approval-flow.png){width=95%}

# Wireframes

Wireframes are grey boxes on purpose: they fix what is on each page and where, not how it looks. Numbers on them are examples.

## Sign in and sign up

![Sign in, create account and the later two-factor step](../wireframes/01-login.png){width=100%}

- No app shell before sign-in. Password rules and lockout come from the security baseline (PR 5), which is already built, so Sign in arrives in Phase 2; Sign up waits for multi-user support in Phase 4.
- Two-factor sign-in is drawn dashed: Phase 4.

## Dashboard

![Dashboard](../wireframes/02-dashboard.png){width=100%}

- Four summary tiles: balance, today's P&L, open positions, share of today's loss limit used.
- Arrives in Phase 4 with users; until then `/` opens the Autopilot page, which already shows the day's state. P&L history joins in Phase 5.

## Autopilot

![Autopilot: status, discipline meters, managed trades, decision feed and kill switch](../wireframes/11-autopilot.png){width=100%}

- The page a user checks first. Five tiles: mode, discipline state (with the next reset time), today's P&L, share of the daily loss limit used, trades today and losses in a row.
- Managed trades shows each trade's current stop and plan state (open, partial, trailing) and the next planned step. Close is always allowed, because it lowers risk.
- The decision feed lists every candle-close decision with its outcome (taken, skipped, vetoed) and reason, updated live over SSE.
- Controls: mode (Off, Signals only, Autopilot) and the kill switch. Switching to a riskier mode, and resuming after a kill or lockout, takes effect at the next daily reset.

## Markets (built in Phase 1)

![Markets: the Phase 1 page inside the app shell](../wireframes/03-markets.png){width=100%}

- This is the existing page moved into the shell, unchanged. Phase 2 makes cards clickable and adds "+ Follow instrument".

## Instrument detail

![Instrument detail](../wireframes/04-instrument-detail.png){width=100%}

- Candles from the `marketdata` candles already stored since Phase 0, plus the live candle. AI decisions and managed trades are marked on the chart.
- Funding rate and open interest (Phase 2) and news headlines with sentiment (Phase 3), the same context the AI used.
- Buy / Sell open the Trade page (Phase 4) with this symbol filled in.

## Trade

![Trade with order ticket and live risk check](../wireframes/05-trade.png){width=100%}

- Phase 4. Manual trading stays possible, but through the same discipline layer: during a cooldown or lockout the ticket is disabled and says until when.
- Order types: market, limit and stop-loss; a stop-loss is required. The check panel is computed by the backend as the form changes; Review opens a confirm dialog with the exact order.

## Positions & Orders

![Positions and orders](../wireframes/06-positions-orders.png){width=100%}

- Phase 2, read-only except Close. Three tabs: open positions (with the stop now and plan state from the trade manager), pending orders, order history including vetoed decisions. The exchange is the source of truth, so the page shows when it was last reconciled.

## AI Insights

![AI Insights: signal list and the selected signal](../wireframes/07-ai-insights.png){width=100%}

- Phase 2 lists every decision, taken, skipped and vetoed, with the inputs, Claude's reasoning, code-computed levels and size, and the discipline result. Phase 4 adds Approve and place, and Reject, for accounts in approval mode.
- In approval mode a signal expires at the next candle close.

## Strategies & Backtest

![Strategies and backtest](../wireframes/08-strategies-backtest.png){width=100%}

- Phase 3. Strategy versions (prompt, indicators, level and management rules) and their backtests on stored candles, compared with a rule-based baseline. A new version must pass a backtest before it may run on the testnet. The visual rule builder in plain words (when, then, exit) comes later.

## Portfolio / Reports

![Portfolio and reports](../wireframes/09-reports.png){width=100%}

- Phase 5. Statistics for a chosen period (expectancy, win rate, average R, maximum drawdown), cumulative P&L, the go-live readiness checklist (HLD section "Go-live gate"), and the trade journal where the user adds a note to each closed trade. CSV export.

## Settings

![Settings: discipline limits, pending changes and today's state](../wireframes/10-settings.png){width=100%}

- Discipline (Phase 2): trading mode, daily loss limit, maximum trades per day, risk per trade (hard cap 1%), maximum open positions, cooldown after losses, event blackout window. A stricter value saves at once; a looser one is shown as pending until the next daily reset and can be cancelled. "No size increase after a loss" and "stop on the exchange" are always on.
- Event calendar (Phase 2, admin): add high-impact events by hand; an automatic feed replaces this in Phase 3.
- Exchange connections: Phase 2 uses the owner's testnet key from `.env` (`docs/setup/credentials.md`). Phase 4 adds per-user keys pasted here, stored encrypted, with a test-connection button. Zerodha appears later.
- Other tabs: Notifications (Telegram link code, Phase 4), Profile, Security (password, active sessions, two-factor in Phase 4).

# Delivery by phase

Each phase builds its pages side by side with the backend that feeds them, as separate frontend and backend pull requests.

| Phase | Frontend adds | Needs from the backend |
|---|---|---|
| 1 (built) | Markets: price cards, live chart, feed badge | Live prices API and SSE stream |
| 2a | App shell and routing; Sign in; Instrument detail; AI Insights (decisions, read only); "+ Follow" on Markets | Auth (built), candles and context API, decisions API and SSE events |
| 2b | Settings › Discipline and Event calendar; kill switch in the top bar; discipline state badge | Discipline profile, pending changes, events, kill switch endpoints |
| 2c | Autopilot page; Positions & Orders | Autopilot status, managed trades, positions and orders (reconciled), decision feed (SSE) |
| 3 | Strategies & Backtest; news and sentiment on Instrument detail and AI Insights | Backtest runs, strategy versions, news and sentiment |
| 4 | Sign up, two-factor, Dashboard, Trade, approve mode on AI Insights, Settings › Exchange connections and Notifications | Multi-user, encrypted keys, approvals, Telegram link, manual orders |
| 5 | Portfolio / Reports, trade journal, go-live readiness | Journal, P&L series, scorecard |
| 6 | LIVE badge and live-mode confirmations | Live trading switch behind the go-live gate |

# Concepts used

| Term | Meaning |
|---|---|
| Sitemap | The list of pages and how they nest. It answers "what pages exist?", not "how do users move?". |
| User journey (flow) | The path a user takes through several pages to reach a goal, including where the app can stop them. |
| Wireframe | A low-fidelity sketch of one page: layout and content without visual styling. Cheap to change, so decisions happen here before code. |
| App shell | The layout shared by all signed-in pages (top bar, sidebar). Built once as a layout component; pages render inside it. |
| Client-side routing | The browser URL selects which page component renders, without a full page reload. Planned with React Router (ADR-0011). |
| Protected route | A route that redirects to sign-in when there is no valid session. |
| Kill switch | One control that stops all trading at once: cancels orders, closes positions and locks trading until the next reset. |
| Decision feed | A live list of what the autopilot decided at each candle close and why, including skips and vetoes. |

To explore: open any `docs/design/wireframes/*.svg` on GitHub to see a page; change a page in `tools/make_wireframes.py` and run `tools/render-wireframes.sh` to see the effect.
