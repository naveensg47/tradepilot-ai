---
title: "TradePilot AI"
subtitle: "UI Sitemap, Navigation and Wireframes"
author: "Naveen (owner) · prepared with Claude"
date: "Version 1.4 · 1 January 2027"
---

# Document control

| Field | Value |
|---|---|
| Document | UI sitemap, navigation flows and page wireframes |
| Version | 1.4 (pages as built on 2 January 2027, up to ADR-0213) |
| Owner | Naveen |
| Status | Draft for review |
| Companion documents | Architecture and HLD: `TradePilot-Architecture-HLD.docx`; Technical Design: `TradePilot-Technical-Design.docx`; decisions ADR-0011 (navigation), ADR-0014 (autonomous trading), ADR-0015 (regime, tilt, debrief, shadow mode) and ADR-0020 (checklist score, latency watchdog, panic button, sleep mode, what-if report) in `docs/adr/` |
| Sources | Text: `docs/design/src/ui-design.md`. Diagrams: `docs/design/diagrams/12-14*.mmd` (Mermaid; 15 and 16 are shared with the HLD). Wireframes: `docs/design/tools/make_wireframes.py` → `docs/design/wireframes/*.svg`. Regenerate everything with `docs/design/tools/build-docs.sh` |

**How to read this document.** Section 3 is the map of every page. Section 5 shows how a user moves between pages for the two journeys that matter most. Section 6 has one wireframe per page. Section 7 says which phase builds what, so the UI grows side by side with the backend.

**Legend.** In diagrams, dark blue boxes are built and dashed grey boxes are planned. On each wireframe, the badge in the top-right corner names the phase that builds the page: a filled badge means built, a dashed badge means planned. Yellow sticky notes describe behaviour a still picture cannot show.

**Phase numbers.** Phase 1 is built. Later phase numbers follow the HLD roadmap as re-sequenced on 7 December 2026 (ADR-0014): 2 signals and paper autopilot, 3 news, sentiment, backtesting and daily debrief, 4 users, alerts, approval mode and tilt detector, 5 journal, reports, go-live gate and shadow mode, 6 deployment and live trading. If that plan changes, the badges change with it.

# Purpose and scope

The web app is where a user signs in, sets their discipline limits, turns the autopilot on or off, watches what it decides and why (including every trade it skipped), follows the trades it manages, can stop everything with one kill switch, and sees results. Only one page exists today: the live price view from Phase 1. This document plans the rest so that each phase adds pages to a known structure instead of inventing navigation as it goes.

In scope: the list of pages and their routes, the app shell (top bar and sidebar), the main journeys, a low-fidelity wireframe per page, and the phase each page lands in. Out of scope: colours, fonts and final visual design (pages follow the Phase 1 dark theme when built), and component-level code (Technical Design document).

# UI principles

| Principle | What it means on screen |
|---|---|
| Safety is visible | A **TESTNET** (or **LIVE**) badge and the **kill switch** are always in the top bar. The discipline state (active, cooldown, locked) is shown wherever a trade can start. |
| Discipline over impulse | No screen offers a way around a limit. Loosening a limit shows as "pending until 00:00"; a vetoed trade shows the rule that stopped it. |
| Coach, don't scold | The tilt pause and the daily debrief speak calmly and name the behaviour or the fact, never blame. The goal is a trader who learns, not one who fights the app. |
| Show the patience | Skipped and vetoed decisions are listed next to taken ones, so the user sees the system *not* trading, which is most of what discipline looks like. |
| One click to the market | Search in the top bar jumps to any instrument. Every price, position and signal links to its instrument. |
| Explain every decision | AI Insights shows the reasoning, the inputs, the levels and size (computed by code) and the discipline result for every decision, never only a verdict. |
| Live, and honest about it | Prices update over SSE. The feed status (browser to backend, backend to Delta) is always visible, and stale data is greyed rather than shown as current. |
| Same shell everywhere | After sign-in every page uses one layout: top bar, left sidebar, page title, content. A user learns the layout once. |
| Grows by phase | Each page appears only when its backend exists. A sidebar entry is hidden until its page is built, so the app never shows empty screens. |

# Sitemap

![UI sitemap with the phase each page lands in](../diagrams/12-ui-sitemap.png){width=100%}

## Pages as built (December 2026)

After signing in, the user chooses a broker account at `/accounts` (ADR-0196). Each account is a workspace with its own menu, top bar, settings and accent colour, and a switcher next to the logo changes it. The address decides: Zerodha is everything under `/zerodha`, Delta everything else. Signing in and Telegram belong to the person and are reachable from both.

| Zerodha menu | Route | What it shows today |
|---|---|---|
| Home | `/zerodha` | Market open or closed, paper result today, running and in total, India VIX; Nifty and Sensex with their day, who leads and the usual move; each trade type today; paper trades; sectors and large shares (ADR-0199) |
| Charts | `/zerodha/charts?market=` | Candles of 1m, 5m, 15m, 1h and 1 day with the day's key prices and the paper trades drawn in; the chosen trade's plan |
| Charts, Trade a past day | `/zerodha/past-day`, and `/past-day` for Delta | A closed day played on the chart as if live, traded by the strategies and, after its cost is shown and accepted, by the AI (ADR-0200). It works like a live screen: booked and running money, open and closed trades by strike with each option's price, and that day's option chain, all as of the clock and marked as estimated (ADR-0213). "You against the AI": the user trades a hidden day and sees at the end how the others did, with a record of all days (ADR-0203). "Hardest days": the days the market moved most and what the strategies would have done to the account on each (ADR-0204). `?practice` opens today's practice round; a card on both Home pages shows its stars and the row of days (ADR-0205) |
| Options | `/zerodha/options?market=` | Calls and puts near the price for the next expiry; for the chosen one the cost of a lot, the loss per day and the break-even. Marked as worked out until Kite is connected |
| Trades | `/zerodha/trades` and `/scalp`, `/intraday`, `/swing` below it | Running and ended paper trades; per type the rule, its test on past prices and its result (ADR-0197) |
| Trade film | `/zerodha/trades/:id`, and `/positions/:id` for Delta | A finished trade played back candle by candle, with what the app thought and did at each step (ADR-0206) |
| Strategies | `/zerodha/strategies` | Per trade type and index the strategy in use and those found on past prices, with their checks; search again, use one, go back (ADR-0201) |
| Strategies, League | `/zerodha/strategies/league`, and `/strategies/league` for Delta | Every strategy on paper with equal money, only on prices after it joined; moves up after 30 trades in profit (ADR-0201) |
| Results | `/zerodha/results` | Result after charges over 7 days, 30 days or all: curve, per trade type, per index, per day, in rupees |
| Settings | `/zerodha/settings` and `/alerts`, `/security` below it | What works without a Zerodha connection and what one would add; the Nifty and Sensex alert; sign-in security |

The next table is the Delta account's menu, in its order. The page inventory below it is the first plan and is kept for the reasons behind it; where the two differ, this table is right.

| Menu | Route | What it shows today |
|---|---|---|
| Home | `/` | One panel first: the true state, what runs now, what comes next, what needs a look; then today's numbers, the trades forming now with start, target and stop (ADR-0210), what earns (the two tested rules with what they wait for and what they made, ADR-0208), prices, waiting trades, last trades, the morning plan and the tests that are running with their answer dates (ADR-0042, ADR-0123, ADR-0162, ADR-0194) |
| Trades | `/positions`, `/review/journal` | Open and finished trades by type, each with its strategy, reason, result, the AI's opinion on trades of a fixed rule (ADR-0175) and what the AI learned; cards for the multi-day trades, the trades at fixed hours (ADR-0209) and the sideways trial with a switch each. Journal: every closed trade in full (ADR-0114, ADR-0129, ADR-0135, ADR-0145, ADR-0146) |
| Charts | `/markets`, `/markets/:symbol`, `/markets/side-by-side`, `/replay` | Live prices; the chart with trades, levels, the AI's plan and "Ask the AI"; Bitcoin and gold side by side; any past day played again (ADR-0066, ADR-0124 to ADR-0126) |
| Autopilot | `/autopilot`, `/autopilot/ideas`, `/autopilot/news`, `/insights`, `/review/missed`, `/autopilot/setup` | Now: status, limits used, "Why no trades?", morning report. Ideas: the AI's ideas on paper and what the rules said. News: this week's US news, each with how far the same news moved bitcoin and gold before (ADR-0167) and which way either side of the forecast usually sends them (ADR-0210), and the news trades with their switch (ADR-0168). AI Insights: every decision with its reason. Missed: plans that were not taken. Setup: test account or real money, where orders go, second looks (ADR-0134, ADR-0165) |
| Strategies | `/strategies`, `/review/decisions`, `/review/lab` | One tab each for Scalp, Intraday and Swing: the strategy in use per market, its trial, its own trade record, found strategies and how earlier picks did afterwards (ADR-0136, ADR-0139, ADR-0147, ADR-0148); "Test the AI" (ADR-0137). Practice record: AI calls next to paper results. Strategy lab: past comparisons |
| Results | `/reports`, `/my-trades` | Reports: results after fees, go-live check, what-if report. My own trades: the trader's own trades from Delta's history files (ADR-0160, ADR-0161) |
| Settings | `/settings/*` | Discipline with trading moods and the standard value next to each limit (ADR-0163), Signals, Alerts, Sleep, Quiet markets, Delta account, Security |

The pages inside an area are tabs on it, and its menu entry stays lit on all of them. Below 1024 px the menu is a bar at the bottom with Home, Trades, Charts, Autopilot and More, which opens the rest (ADR-0166). `/panic` closes everything from the phone (ADR-0051); it is not in the menu, because "Stop everything" on every page does the same.

Reports, Trades and Strategies have a Testnet / Real money choice, which starts on the account in use (ADR-0153). "Trades won" means the same on every page: placed trades that made money after fees, with the count and the period (ADR-0164).

A manual Trade page, the tilt pause and shadow mode were left out on Naveen's decision of 14 December 2026: trades are only taken by the autopilot.

## Page inventory

| Page (sidebar order) | Route | What the user does there | Main backend data | Phase |
|---|---|---|---|---|
| Sign in | `/login` | Sign in; lockout after repeated failures | `POST /api/v1/auth/login`, refresh token (built) | 2 |
| Sign up | `/signup` | Create an account | `POST /api/v1/auth/register` | 4 |
| Two-factor code | `/login/2fa` | Enter an authenticator code | 2FA verify endpoint | 4 |
| Dashboard | `/` | See balance, today's P&L, autopilot state, open positions, latest decisions, watchlist | account summary, positions, decisions, tickers | 4, grows each phase (until then `/` opens Autopilot) |
| Autopilot | `/autopilot` | See mode and discipline state, limits used today, managed trades and the decision feed; switch mode; kill switch | autopilot status, discipline state, managed trades, decisions (SSE) | 2 |
| Daily debrief | `/autopilot/debrief/:date` | Read the evening AI summary: what happened, why, and observations offered as proposals to backtest | daily debrief | 3 |
| Markets | `/markets` | Watch live prices of followed instruments | `/api/v1/market/tickers`, SSE `/stream` | **1 (built)** |
| Instrument detail | `/markets/:symbol` | Candle chart with decisions marked, order book, funding and open interest; news from Phase 3 | candles, order book, context | 2 |
| AI Insights | `/insights`, `/insights/:decisionId` | Read every decision (taken, skipped, vetoed) with reasoning, levels, size and discipline result; approve or reject in approval mode | decisions; approve / reject (Phase 4) | 2, approve mode 4 |
| Positions & Orders | `/positions` | Follow managed trades (stop now, plan state), close a position, read order history | positions, orders (reconciled with Delta) | 2 |
| Trade | `/trade?symbol=` | Place a manual order; it passes the same discipline layer as the autopilot, and the tilt detector can pause manual trading | discipline pre-check, tilt state, orders | 4 |
| Strategies & Backtest | `/strategies`, `/strategies/:id`, `/strategies/what-if` | Strategy versions, backtest results, comparison with a rule-based baseline, weekly what-if report | strategy versions, backtest runs | 3 |
| Portfolio / Reports | `/reports` | P&L over time, performance scorecard, go-live readiness, You vs AI (shadow mode), trade journal with notes, CSV export | journal, P&L series, scorecard, shadow trades | 5 |
| Settings | `/settings/:tab` | Discipline limits, event calendar (admin), exchange connections, notifications, profile, security | discipline profile, pending changes, events, credentials | 2 (exchange keys and notifications 4) |
| Panic (phone) | `/panic` | One large button that closes everything and stops the autopilot, with exposure shown first; installable to the phone home screen | kill switch endpoint, autopilot status | 4 |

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
- **Kill switch:** from any page, one click plus a confirmation dialog; on the phone, the `/panic` page or Telegram `/panic` (Phase 4) that names what will happen (cancel orders, close positions, lock until the next reset). Telegram gets the same command in Phase 4.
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

- The page a user checks first. Five tiles: mode, discipline state (with feed lag and the next reset time), today's P&L, share of the daily loss limit used, trades today and losses in a row.
- Managed trades shows each trade's current stop and plan state (open, partial, trailing) and the next planned step. Close is always allowed, because it lowers risk.
- The decision feed lists every candle-close decision with its outcome (taken, skipped, vetoed), its checklist score and reason, updated live over SSE. A latency pause shows as "paused: feed lag 1.4 s" and clears by itself.
- Every decision and the Instrument detail header show the market regime (trending up or down, ranging, chaotic). In a chaotic market the feed shows "stayed out" instead of a trade.
- A "Daily debrief" link opens the evening summary (Phase 3).
- "Why no trades?" (ADR-0029, built): for the last 72 hours, per market and style, how many candle closes were checked, how many became trade ideas, the top reasons the rest were skipped, what the safety checks said, AI spend today, and one "Fix first" line (orders blocked by Delta, ideas stopped by a check, or trades going to practice mode).
- Controls: mode (Off, Signals only, Autopilot) and the kill switch. Switching to a riskier mode, and resuming after a kill or lockout, takes effect at the next daily reset.

## Daily debrief

![Daily debrief: the evening AI summary and its proposals](../wireframes/12-daily-debrief.png){width=100%}

- Phase 3 in the app, Phase 4 also on Telegram. Written once a day (default 21:00 IST) by one Claude call over the day's stored facts; every number comes from the journal.
- Observations are proposals. "Send proposal to backtest" creates a draft strategy version; nothing changes in live trading until that version passes backtest and paper trading (ADR-0015).

## Markets (built in Phase 1)

![Markets: the Phase 1 page inside the app shell](../wireframes/03-markets.png){width=100%}

- This is the existing page moved into the shell, unchanged. Phase 2 makes cards clickable and adds "+ Follow instrument".

## Instrument detail

![Instrument detail](../wireframes/04-instrument-detail.png){width=100%}

- Candles from the `marketdata` candles already stored since Phase 0, plus the live candle. AI decisions and managed trades are marked on the chart.
- Funding rate and open interest (Phase 2) and news headlines with sentiment (Phase 3), the same context the AI used.
- Buy / Sell open the Trade page (Phase 4) with this symbol filled in.
- "Analyse now" (ADR-0029, built): runs the autopilot's own rules and the AI on the newest closed candle of this market's style and shows the verdict (Buy now, Watch, Stay out) with entry, stop-loss and targets in points. The plan is drawn on the chart like a long/short tool: a red box from entry to stop-loss and a green box from entry to the targets (stronger up to target 1). It never places a trade.

## Trade

![Trade with order ticket and live risk check](../wireframes/05-trade.png){width=100%}

- Phase 4. Manual trading stays possible, but through the same discipline layer: during a cooldown or lockout the ticket is disabled and says until when.
- Tilt detector: revenge patterns in manual trading (an entry soon after a loss, size up after a loss, rising trade rate, a widened stop) pause manual trading for 30 minutes with a calm message naming the behaviour. The autopilot keeps managing open trades.
- Order types: market, limit and stop-loss; a stop-loss is required. The check panel is computed by the backend as the form changes; Review opens a confirm dialog with the exact order.

## Positions & Orders

![Positions and orders](../wireframes/06-positions-orders.png){width=100%}

- Phase 2, read-only except Close. Three tabs: open positions (with the stop now and plan state from the trade manager), pending orders, order history including vetoed decisions. The exchange is the source of truth, so the page shows when it was last reconciled.
- Built in Phase 2c part 1 as two sections. "Trades by the autopilot" lists each trade with a plain status (Sending, Checking with Delta, Waiting for entry price, Open, Closed, Not filled), its plan (entry, stop-loss, take-profit) and its result after fees; "What happened" expands the step-by-step log. "On Delta right now" shows the balance, open positions and orders waiting, read straight from Delta. Close buttons and the trade manager's plan state come in part 2.
- Built in Phase 2c part 2 (ADR-0026). An open trade shows a second pill with the manager's stage (Waiting for target 1, Stop at break-even, Trailing stop, Closing), "Stop-loss now" once the stop has moved, and one sentence with the next step (for example "Next: at 97,000 the app takes 2 of 4 contracts off and moves the stop to break-even. If 97,000 is not reached by 16:05, it closes the trade."). "Close trade" (or "Cancel entry" for a waiting entry) asks once inline ("Yes, close" / "Keep it"), never a browser dialog. New closing reasons read "Stopped at break-even", "Trailing stop hit", "Closed: target 1 did not come in time", "Closed early: the AI turned the other way" and "Closed by you".
- The Autopilot page gained a "Where trades go" card: "Practice only" (paper) or "Delta testnet". Switching to the testnet asks once more, and the card says why it cannot switch when keys are missing or the live switch is off.

## AI Insights

![AI Insights: signal list and the selected signal](../wireframes/07-ai-insights.png){width=100%}

- Phase 2 lists every decision, taken, skipped and vetoed, with the inputs, Claude's reasoning, code-computed levels and size, and the discipline result. Phase 4 adds Approve and place, and Reject, for accounts in approval mode.
- In approval mode a signal expires at the next candle close.

## Strategies & Backtest

![Strategies and backtest](../wireframes/08-strategies-backtest.png){width=100%}

![What if: the week's decisions replayed under other rules](../wireframes/14-what-if.png){width=100%}

- **As built in 3a (ADR-0027).** One page at `/strategies`. On the left are past runs, newest first, each showing its result after fees. On the right is the form: instrument, candle size, last 30, 60 or 90 days, starting balance, and where ideas come from ("Every trend setup" or "The AI's past signals"). A folded "What if…" section holds risk per trade, the share taken at target 1, trailing stop distance, candles to reach target 1, trades per day and the daily loss limit. Each field shows the live value as its placeholder, and empty fields keep the live setting. The result opens with one plain sentence ("Made $X (+Y%) on $Z over N trades, after $F in fees"). An amber note appears when fees took a quarter or more of the profit. Below that come tiles for the average per trade in R, win rate, worst drop and trades, then the balance curve, how trades ended, why ideas were not taken, and folded sections for every trade and the rules used (with the version fingerprint). The rule-based baseline comparison and the What if tab come later in Phase 3.
- Phase 3. Strategy versions (prompt, indicators, level and management rules) and their backtests on stored candles, compared with a rule-based baseline. A new version must pass a backtest before it may run on the testnet. The visual rule builder in plain words (when, then, exit) comes later.
- What if tab (Phase 3, weekly on Sunday 20:00 IST; on Telegram from Phase 4): the week's recorded decisions that had a plan, replayed with the simulated broker and trade manager under four rules (actual, every signal, high score only, none) and a sweep of minimum scores. No AI calls. Findings are proposals that become a new strategy version only through the proof ladder.

## Portfolio / Reports

![Portfolio and reports](../wireframes/09-reports.png){width=100%}

- Phase 5. The **You vs AI** tab compares the user's own trades with shadow mode: the AI trading a simulated copy of the account on the same live prices, never placing orders. Same metrics side by side, plus the trades where the two disagreed.
- Statistics for a chosen period (expectancy, win rate, average R, maximum drawdown), cumulative P&L, the go-live readiness checklist (HLD section "Go-live gate"), and the trade journal where the user adds a note to each closed trade. CSV export.

## Settings

![Settings: discipline limits, pending changes and today's state](../wireframes/10-settings.png){width=100%}

- Discipline (Phase 2): trading mode, daily loss limit, maximum trades per day, risk per trade (hard cap 1%), maximum open positions, cooldown after losses, event blackout window. A stricter value saves at once; a looser one is shown as pending until the next daily reset and can be cancelled. "No size increase after a loss", "stop on the exchange" and the latency watchdog are always on.
- Trading mood (ADR-0132, built): Calm, Balanced or Bold at the top of Discipline sets risk per trade, trades per day, minimum score, good-day protection and Recovery mode together. A tap previews each change and when it starts; nothing is saved until confirmed. Home shows the current mood.
- Minimum checklist score (Phase 2b, default 60): signals below it are skipped. Raising it is immediate; lowering it waits for the reset.
- Sleep mode (Phase 4): a schedule (default 23:30-07:00 IST) or "away until". While it runs, risk is halved, one position at most and the minimum score is 15 higher; Telegram reports only unusual events. It ends at its planned end, not earlier. The Today panel shows the feed lag.
- Signals, trading style (ADR-0029, built): replaces the candle-size choice. Per instrument the user picks Scalp (5-minute candles, first target in points: BTC 200, gold 10), Intraday (15 minutes) or Swing (1 hour). The target check below stays.
- Signals (Phase 2c, ADR-0025, built, replaced by trading style): candle size per instrument (15 minutes, 1 hour, 4 hours; BTC 15 minutes and gold 1 hour by default) as radio cards with a one-line hint each, then one line on what a full day costs in AI checks and dollars against the daily AI budget (amber when it can run out). Below, the target check: pick an instrument and a target in points, press Check, and read which candle size did best, a table (reached target first, average per setup, typical stop, typical time to target), the AI's own signals, and a small note that setups are not trades and results are before fees. Settings has Discipline and Signals tabs.
- Event calendar (Phase 2, admin): add high-impact events by hand; an automatic feed replaces this in Phase 3.
- Exchange connections: Phase 2 uses the owner's testnet key from `.env` (`docs/setup/credentials.md`). Phase 4 adds per-user keys pasted here, stored encrypted, with a test-connection button. Zerodha appears later.
- Other tabs: Notifications (Telegram link code, Phase 4), Profile, Security (password, active sessions, two-factor in Phase 4).

## Panic button on the phone

![Panic button: the phone page and the Telegram command](../wireframes/13-panic-phone.png){width=100%}

- Phase 4; the web kill switch it builds on arrives in Phase 2b. This is the only page designed phone-first.
- The page shows exposure first (positions, orders, money at risk), then one large button that needs a 2-second hold, so a pocket tap does nothing.
- Telegram `/panic` asks once with a button that expires in 60 seconds. Both report exactly what was cancelled and closed.

# Delivery by phase

Each phase builds its pages side by side with the backend that feeds them, as separate frontend and backend pull requests.

| Phase | Frontend adds | Needs from the backend |
|---|---|---|
| 1 (built) | Markets: price cards, live chart, feed badge | Live prices API and SSE stream |
| 2a | App shell and routing; Sign in; Instrument detail; AI Insights (decisions, read only); "+ Follow" on Markets | Auth (built), candles and context API, decisions API and SSE events |
| 2b | Settings › Discipline (with minimum checklist score) and Event calendar; kill switch in the top bar with result summary; discipline state badge; checklist score line on AI Insights; feed lag on Settings › Today | Discipline profile, pending changes, events, kill switch endpoint, checklist score, latency watchdog state |
| 2c (built) | Autopilot page with "Where trades go"; Positions & Orders with the trade manager's plan and Close; Settings › Signals (candle size, AI cost, target check) | Autopilot status, managed trades, positions and orders (reconciled), decision feed (SSE) |
| 2a (addition) | Regime label on Instrument detail, AI Insights and the decision feed | Regime on each analysis run |
| 3 (trading styles, built) | Settings › Signals style picker; "Analyse now" with green target and red stop zones on Instrument detail; "Why no trades?" on Autopilot; style choice in the backtest form | Trading styles, live analysis, why-no-trades report (ADR-0029) |
| 3 | Strategies & Backtest (with regime playbooks and the What if tab); news and sentiment on Instrument detail and AI Insights; Daily debrief | Backtest runs, strategy versions, news and sentiment, daily debrief, what-if reports |
| 4 | Sign up, two-factor, Dashboard, phone `/panic` page (PWA), Sleep mode in Settings, Trade with the tilt pause, approve mode on AI Insights, Settings › Exchange connections and Notifications | Multi-user, encrypted keys, approvals, Telegram link, debrief, what-if and `/panic`, sleep sessions, manual orders, tilt detector |
| 5 | Portfolio / Reports, trade journal, go-live readiness, You vs AI | Journal, P&L series, scorecard, shadow trades |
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
| Market regime | The kind of market right now (trending, ranging, chaotic); shown as a label wherever decisions appear. |
| Tilt pause | A short, unskippable break in manual trading when revenge patterns are detected. |
| Checklist score | A 0-100 score per signal from pass/fail checks, shown with ✓ and ✗ so it reads at a glance. |
| PWA | Progressive web app: a web page that can be installed on a phone's home screen like an app. |
| Decision feed | A live list of what the autopilot decided at each candle close and why, including skips and vetoes. |

To explore: open any `docs/design/wireframes/*.svg` on GitHub to see a page; change a page in `tools/make_wireframes.py` and run `tools/render-wireframes.sh` to see the effect.
