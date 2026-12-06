---
title: "TradePilot AI"
subtitle: "UI Sitemap, Navigation and Wireframes"
author: "Naveen (owner) · prepared with Claude"
date: "Version 1.0 · 6 December 2026"
---

# Document control

| Field | Value |
|---|---|
| Document | UI sitemap, navigation flows and page wireframes |
| Version | 1.0 (Markets page built in Phase 1; every other page planned) |
| Owner | Naveen |
| Status | Draft for review |
| Companion documents | Architecture and HLD: `TradePilot-Architecture-HLD.docx`; Technical Design: `TradePilot-Technical-Design.docx`; decision ADR-0011 in `docs/adr/` |
| Sources | Text: `docs/design/src/ui-design.md`. Diagrams: `docs/design/diagrams/12-14*.mmd` (Mermaid). Wireframes: `docs/design/tools/make_wireframes.py` → `docs/design/wireframes/*.svg`. Regenerate everything with `docs/design/tools/build-docs.sh` |

**How to read this document.** Section 3 is the map of every page. Section 5 shows how a user moves between pages for the two journeys that matter most. Section 6 has one wireframe per page. Section 7 says which phase builds what, so the UI grows side by side with the backend.

**Legend.** In diagrams, dark blue boxes are built and dashed grey boxes are planned. On each wireframe, the badge in the top-right corner names the phase that builds the page: a filled badge means built, a dashed badge means planned. Yellow sticky notes describe behaviour a still picture cannot show.

**Phase numbers.** Phase 1 is built. Later phase numbers follow the order in the HLD roadmap (analysis and signals, then users and security, risk engine, approvals and execution, journal and reports). If that plan changes, the badges change with it.

# Purpose and scope

The web app is where a user signs in, connects an exchange key, watches the market, reviews AI suggestions, places and tracks trades, and sees results. Only one page exists today: the live price view from Phase 1. This document plans the rest so that each phase adds pages to a known structure instead of inventing navigation as it goes.

In scope: the list of pages and their routes, the app shell (top bar and sidebar), the main journeys, a low-fidelity wireframe per page, and the phase each page lands in. Out of scope: colours, fonts and final visual design (pages follow the Phase 1 dark theme when built), and component-level code (Technical Design document).

# UI principles

| Principle | What it means on screen |
|---|---|
| Safety is visible | A **TESTNET** badge is always in the top bar. Every order form shows the live risk check before the button. Nothing is placed from an AI suggestion without an explicit Approve. |
| One click to the market | Search in the top bar jumps to any instrument. Every price, position and signal links to its instrument. |
| Explain, then ask | AI Insights shows the reasoning and the levels (computed by code) before the Approve button, never only a verdict. |
| Live, and honest about it | Prices update over SSE. The feed status (browser to backend, backend to Delta) is always visible, and stale data is greyed rather than shown as current. |
| Same shell everywhere | After sign-in every page uses one layout: top bar, left sidebar, page title, content. A user learns the layout once. |
| Grows by phase | Each page appears only when its backend exists. A sidebar entry is hidden until its page is built, so the app never shows empty screens. |

# Sitemap

![UI sitemap with the phase each page lands in](../diagrams/12-ui-sitemap.png){width=100%}

## Page inventory

| Page (sidebar order) | Route | What the user does there | Main backend data | Phase |
|---|---|---|---|---|
| Sign up | `/signup` | Create an account | `POST /api/v1/auth/register` | 3 |
| Sign in | `/login` | Sign in; lockout after repeated failures | `POST /api/v1/auth/login`, refresh token | 3 |
| Two-factor code | `/login/2fa` | Enter an authenticator code | 2FA verify endpoint | later |
| Dashboard | `/` | See balance, today's P&L, open positions, latest signals, watchlist | account summary, positions, signals, tickers | 3, grows each phase |
| Markets | `/markets` | Watch live prices of followed instruments | `/api/v1/market/tickers`, SSE `/stream` | **1 (built)** |
| Instrument detail | `/markets/:symbol` | Candle chart, order book, recent trades; start a Buy or Sell | candles, order book, trades | 2 |
| Trade | `/trade?symbol=` | Place and cancel market, limit and stop-loss orders | risk pre-check, orders | 5 |
| Positions & Orders | `/positions` | Track and close positions; cancel pending orders; read history | positions, orders (reconciled with Delta) | 5 |
| AI Insights | `/insights`, `/insights/:signalId` | Read each signal's reasoning and levels; approve or reject | signals, approve / reject | 2 read only, 5 approve |
| Strategies & Backtest | `/strategies`, `/strategies/:id` | Define rule-based strategies and test them on past candles | strategies, backtest runs | after v1 |
| Portfolio / Reports | `/reports` | P&L over time, statistics, trade journal with notes, CSV export | journal, P&L series | 6 |
| Settings | `/settings/:tab` | Profile, exchange connections, risk limits, notifications, security | profile, credentials, risk limits | 3 (risk limits 4, notifications 5) |

Routes are real URLs, so the browser Back button works, a page can be bookmarked, and a link in a Telegram alert can open the exact signal (`/insights/41`).

# Navigation model

## App shell

Every signed-in page shares one layout (see any wireframe in section 6):

| Area | Contents |
|---|---|
| Top bar | Product name (links to Dashboard) · instrument search · **TESTNET** badge · live status · notifications bell · user menu (profile, sign out) |
| Left sidebar | The eight pages in the order of the sitemap; the current page is highlighted. Feed status at the bottom. |
| Page header | Page title on the left; page actions (for example Buy / Sell, Export CSV) on the right |
| Content | The page itself |

## Rules

- **Signed-out users** reach only Sign up and Sign in. Any other URL sends them to `/login` and back to the URL they asked for after sign-in.
- **First run:** after the first sign-in with no exchange key connected, the app opens Settings › Exchange connections with a short explanation instead of an empty Dashboard.
- **Cross-links:** Dashboard tiles open their page; any symbol opens Instrument detail; Buy / Sell opens Trade with the symbol filled in; Approve on a signal leads to Positions & Orders once the order is placed; history rows link back to the signal that started them.
- **Screen sizes:** desktop first (1280 px and wider). Below 1024 px the sidebar collapses to icons. A phone layout is not planned for v1; alerts reach the phone through Telegram.

# Key journeys

## First run: from sign-up to a first testnet trade

The journey a new user takes once. The two yellow gates are where the app stops the user: the Delta key must pass a live test call, and every order must pass the risk check.

![First-run journey](../diagrams/13-first-run-flow.png){width=100%}

## Acting on an AI suggestion

The core loop of the product. The AI proposes, code computes the levels, the risk engine checks again at the moment of approval with the live price, and only then is an order sent.

![Approving or rejecting a signal](../diagrams/14-signal-approval-flow.png){width=95%}

# Wireframes

Wireframes are grey boxes on purpose: they fix what is on each page and where, not how it looks. Numbers on them are examples.

## Sign in and sign up

![Sign in, create account and the later two-factor step](../wireframes/01-login.png){width=100%}

- No app shell before sign-in. Password rules and lockout come from the security baseline (PR 5).
- Two-factor sign-in is drawn dashed: planned after v1's core trading pages.

## Dashboard

![Dashboard](../wireframes/02-dashboard.png){width=100%}

- Four summary tiles: balance, today's P&L, open positions, share of today's loss limit used.
- Starts in Phase 3 with balance and watchlist; positions arrive with Phase 5, signals with Phase 2's data, P&L history with Phase 6.

## Markets (built in Phase 1)

![Markets: the Phase 1 page inside the app shell](../wireframes/03-markets.png){width=100%}

- This is the existing page moved into the shell, unchanged. Phase 2 makes cards clickable and adds "+ Follow instrument".

## Instrument detail

![Instrument detail](../wireframes/04-instrument-detail.png){width=100%}

- Candles from the `marketdata` candles already stored since Phase 0, plus the live candle. AI signals are marked on the chart.
- Buy / Sell open the Trade page with this symbol filled in.

## Trade

![Trade with order ticket and live risk check](../wireframes/05-trade.png){width=100%}

- Order types: market, limit and stop-loss, with optional stop-loss and take-profit attached.
- The risk check panel is computed by the backend as the form changes. Review opens a confirm dialog with the exact order; a failed check disables the button and says why.

## Positions & Orders

![Positions and orders](../wireframes/06-positions-orders.png){width=100%}

- Three tabs: open positions, pending orders, order history. The exchange is the source of truth, so the page shows when it was last reconciled.

## AI Insights

![AI Insights: signal list and the selected signal](../wireframes/07-ai-insights.png){width=100%}

- Phase 2 shows signals read only (reasoning, levels, chart). Phase 5 adds Approve and place, and Reject.
- A signal expires at the next candle close; expired signals move to the Expired tab.

## Strategies & Backtest

![Strategies and backtest](../wireframes/08-strategies-backtest.png){width=100%}

- Rule builder in plain words (when, then, exit) over the same indicators the analysis uses; backtest on stored candles. Planned after v1.

## Portfolio / Reports

![Portfolio and reports](../wireframes/09-reports.png){width=100%}

- Statistics for a chosen period, cumulative P&L, and the trade journal where the user adds a note to each closed trade. CSV export.

## Settings

![Settings: exchange connections and risk limits](../wireframes/10-settings.png){width=100%}

- Exchange connections: paste the Delta demo key and secret (stored encrypted), test the connection, see the permissions found. "How to create a demo key" links to `docs/setup/credentials.md`. Zerodha appears later.
- Risk limits (Phase 4): maximum loss per day, maximum position size, risk per trade, and trading mode (approve every trade).
- Other tabs: Profile, Notifications (Telegram link code), Security (password, active sessions, two-factor later).

# Delivery by phase

Each phase builds its pages side by side with the backend that feeds them, as separate frontend and backend pull requests.

| Phase | Frontend adds | Needs from the backend |
|---|---|---|
| 1 (built) | Markets: price cards, live chart, feed badge | Live prices API and SSE stream |
| 2 | App shell and routing; Instrument detail; AI Insights (read only); "+ Follow" on Markets | Candles and order book API; signals API and SSE events |
| 3 | Sign up, Sign in, Dashboard (first version), Settings: Profile, Exchange connections, Security | Auth (security baseline), encrypted credentials, test-connection endpoint, account balance |
| 4 | Settings: Risk limits; risk usage tile on Dashboard | Risk engine and limits API |
| 5 | Trade, Positions & Orders, Approve / Reject on AI Insights, Settings: Notifications | Order placement and cancel, positions, reconciliation, approvals, Telegram link |
| 6 | Portfolio / Reports, trade journal | Journal and P&L series |
| After v1 | Strategies & Backtest, two-factor sign-in, Zerodha connection | Backtest engine, 2FA, Zerodha adapter |

# Concepts used

| Term | Meaning |
|---|---|
| Sitemap | The list of pages and how they nest. It answers "what pages exist?", not "how do users move?". |
| User journey (flow) | The path a user takes through several pages to reach a goal, including where the app can stop them. |
| Wireframe | A low-fidelity sketch of one page: layout and content without visual styling. Cheap to change, so decisions happen here before code. |
| App shell | The layout shared by all signed-in pages (top bar, sidebar). Built once as a layout component; pages render inside it. |
| Client-side routing | The browser URL selects which page component renders, without a full page reload. Planned with React Router (ADR-0011). |
| Protected route | A route that redirects to sign-in when there is no valid session. |

To explore: open any `docs/design/wireframes/*.svg` on GitHub to see a page; change a page in `tools/make_wireframes.py` and run `tools/render-wireframes.sh` to see the effect.
