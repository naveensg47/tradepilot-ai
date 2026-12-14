# Architecture Decision Records

An ADR records one significant decision: the context, what we chose, the alternatives and the
consequences. They are short and never edited after acceptance; a later ADR supersedes an earlier one.

| #                                                             | Decision | Status |
|---------------------------------------------------------------|---|---|
| [0001](0001-modular-monolith.md)                              | Modular monolith, not microservices | Accepted |
| [0002](0002-spring-boot-4-and-restclient.md)                  | Spring Boot 4 and blocking RestClient on virtual threads | Accepted |
| [0003](0003-exchange-port-and-adapter.md)                     | Exchange access through a port/adapter (hexagonal) | Accepted |
| [0004](0004-candle-close-by-rest-polling.md)                  | Detect candle closes by REST polling in Phase 0 | Accepted |
| [0005](0005-gradle-over-maven.md)                             | Gradle (Kotlin DSL) over Maven | Accepted |
| [0006](0006-git-workflow.md)                                  | Protected master, feature branches, reviewed PRs | Accepted |
| [0007](0007-delta-websocket-live-prices.md)                   | Live prices from Delta's WebSocket, cached in Redis | Accepted |
| [0008](0008-sse-price-stream-to-ui.md)                        | Server-sent events to push prices to the web UI | Accepted |
| [0009](0009-spring-security-jwt.md)                           | Spring Security with JWT access tokens and rotating refresh tokens | Accepted |
| [0010](0010-flyway-schema-and-table-docs.md)                  | Flyway owns the schema; every table documents why it exists | Accepted |
| [0011](0011-ui-app-shell-and-routes.md)                       | Web UI: one app shell with left sidebar, URL routes (React Router) | Accepted |
| [0012](0012-frontend-stack.md)                                | Frontend stack (React, Vite, TanStack Query, Lightweight Charts) and dev proxy | Accepted |
| [0013](0013-stereotype-annotations-over-bean-methods.md)      | Stereotype annotations over `@Bean` factory methods | Accepted |
| [0014](0014-autonomous-trading-with-discipline-guardrails.md) | Autonomous trading (autopilot) behind a non-overridable discipline layer; proof ladder before live | Accepted |
| [0015](0015-regime-tilt-debrief-shadow.md)                    | Market regime switch, tilt detector, daily AI debrief and shadow mode | Accepted |
| [0016](0016-phase-2a-decision-pipeline.md)                    | Phase 2a decision pipeline: ta4j, Claude as setup judge (structured outputs), code for every number; orders reach Delta at once | Accepted |
| [0017](0017-tradingview-style-chart.md)                       | TradingView-style chart on Lightweight Charts with our own candles and AI overlays (vs embed widget, Advanced Charts) | Accepted |
| [0018](0018-browser-session-handling.md)                      | Browser session: access token in memory, refresh token in localStorage, single-flight refresh | Accepted |
| [0019](0019-signal-tracker-paper-trades.md)                   | Signal tracker: every signal followed as a paper trade on live prices, results in R, candle replay after downtime | Accepted |
| [0020](0020-plain-language-insights.md)                       | Plain language first on AI Insights (AI-written 25-word summary, results in money), technical detail behind a fold | Accepted |
| [0021](0020-checklist-score-latency-panic-sleep-whatif.md)    | Checklist score, latency watchdog, panic button, sleep mode and weekly "what if" report | Accepted |
| [0022](0021-real-time-prices-fast-channels.md)                | Real-time prices: merge Delta `l1_orderbook` and `all_trades` onto `v2/ticker`; trading reacts to the in-process event, the UI stream conflates | Accepted |
| [0023](0023-phase-2b-discipline-layer.md)                    | Phase 2b discipline layer: state computed from a trade ledger, one pre-trade gate, paper ledger until 2c, kill switch closes before it cancels | Accepted |
| [0024](0024-phase-2c-bracket-orders.md)                       | Phase 2c execution: bracket orders on the testnet saved before sending, reconciliation as source of truth, paper and real ledgers added up | Accepted |
| [0025](0025-signal-candle-size-target-check-ai-budget.md)      | Signal candle size per instrument (15m, 1h, 4h), a free replay "target check" for the trader's point targets, and a daily AI budget in dollars | Accepted |
| [0026](0026-phase-2c-trade-manager.md)                        | Phase 2c trade manager: partial exit at target 1, break-even, ATR trailing stop, time stop, early exit on an opposite signal, close by hand; stops only tighten | Accepted |
| [0027](0027-phase-3a-backtest-and-strategy-versions.md)          | Phase 3a backtest: replay through the live rules with a pessimistic simulated broker and fees, no AI calls, strategy versions by fingerprint | Accepted |
| [0028](0028-phase-3b-news-sentiment-calendar-feeds.md)        | Phase 3b news, Fear and Greed and an automatic economic calendar from free feeds, read on a schedule; news is AI context only (prompt v3), never a signal | Accepted |
| [0029](0029-trading-styles-code-candidates-structure-stops.md)   | Trading styles (Scalp 5m point targets, Intraday, Swing), code setup candidates before the AI (prompt v4), swing-point stops, gold weekend pause, Analyse now, Why no trades | Accepted |
| [0030](0030-strategy-lab-history-search-holdout.md)            | Strategy lab: two years of real-market public candles in their own table, a fast code-only search chosen on older months and judged on unseen months, adopt per instrument and style | Accepted |
| [0031](0031-trade-adopted-strategy-as-tested.md)               | The autopilot trades an adopted strategy as tested: shared entry rules, its fixed stop and target, AI still confirms, the trade manager follows its break-even and time limit | Accepted |
| [0032](0032-regime-playbooks.md)                                 | Regime playbooks: label history with the live regime classifier, search strategies per kind of market, combine and judge them as one account, adopt a playbook; live regime picks the part, stand aside otherwise | Accepted |
| [0033](0033-entry-filters-big-picture-busy-hours.md)          | Entry filters for scalps: only with the 1h and 4h trend ("Big picture"), only in London and New York hours, decided by code before the AI; the open trade drawn live on the chart | Accepted |
| [0034](0034-analyse-real-market-trade-on-testnet.md)          | Analyse real-market candles (chart a trader sees), keep orders on the testnet moved to its live price with the same point distances; skip if the testnet strays over 0.5% | Accepted |
| [0035](0035-price-action-reader.md)                              | Price action reader: structure, key levels, candle shapes; sweep, retest, momentum break and continuation setups with the chart's own stop and next level, before the indicator setups; prompt v5 with gold macro drivers | Accepted |
| [0036](0036-prediction-scorecard.md)                             | Prediction scorecard: every call (direction, entry, stop, TP1-3) against what happened, win rate and points per instrument, from the signal tracker | Accepted |
| [0037](0037-ai-reads-the-market-itself.md)                        | The AI reads the market itself every 15 minutes when code finds no setup and plans its own stop and TP1-TP3; code checks the prices, sizes the trade and keeps the budget; no fixed strategy | Accepted |
| [0038](0038-risk-limits-up-to-50.md)                             | Default risk per trade 3%; every limit the trader sets may go up to 50 (risk, daily loss, leverage, trades); database checks follow | Accepted |
| [0039](0039-ready-trades-multi-timeframe.md)                      | Top-down 4h/1h/15m/5m read; up to two ready trades per read, entered by code the moment the live price reaches the trigger; reads every 5 min in the London and New York opens, 30 min otherwise, at once on a big candle | Accepted |
| [0040](0040-pro-chart-and-ui-layout.md)                          | Trading-terminal chart (zoomed-in 15m, O/H/L/C legend, key levels, AI waiting trades with hover notes, remembered timeframe) and a scannable Autopilot page | Accepted |
| [0041](0041-smarter-exits-target2.md)                            | Smarter exits: at target 2 bank a second part, lock the stop at target 1 or better, then trail 1 ATR toward target 3 | Accepted |
| [0042](0042-home-dashboard-and-navigation.md)                     | Home dashboard (today, open trades at live prices, balance, AI win rate, limits, waiting trades, calls), menu ordered by use with icons, one signed-dollar format | Accepted |
| [0043](0043-nightly-review-and-morning-report.md)                 | Nightly review at 06:30: the AI writes yesterday's lessons (fed into every read) and a morning report; one AI call inside the daily budget | Accepted |
| [0044](0044-fee-aware-first-target.md)                           | Every plan's TP1 is at least twice the round-trip costs (gold 6 points): moved out when the final target allows, otherwise skipped (TARGET_BELOW_COSTS) | Accepted |
| [0045](0045-stronger-model-at-key-moments.md)                     | Stronger model (claude-fable-5-2, high effort) only at key moments: news within 30 min, breakouts, big candles; at most 40% of the $5 daily cap; usual model otherwise | Accepted |
| [0046](0046-trader-feedback-on-ai-calls.md)                      | Thumbs up or down plus a note on any AI read: fed into the next reads on that instrument and into the nightly review; advice, never a rule | Accepted |
| [0047](0047-live-market-inputs.md)                               | Live market inputs at every read: order book liquidity and walls, dollar index, US 10-year yield, crude, high-impact news alerts with forecasts (free sources, fail soft) | Accepted |
| [0048](0048-weekend-pause-all-instruments.md)                     | Weekend pause for every instrument (Friday 17:00 to Sunday 18:00 New York), on by default, switch in Settings; open trades still managed | Accepted |
| [0049](0049-autopilot-page-look-and-call-replay.md)            | Modern Autopilot page (status hero, ring gauges, one card look) and "how this call played out" chart instead of a static one                                                                                              | Accepted |
| [0050](0050-telegram-alerts.md)                                   | Telegram alerts (free Bot API) for trades, targets, closes, ready trades, morning report, safety stops and outages; read from the audit tables as a change feed, per-type switches in Settings | Accepted |
| [0051](0051-phone-panic-button.md)                                | Panic from the phone: Telegram /status and /panic (60-second one-time confirm button, only the trader's private chat), and a phone Panic page with a 2-second hold, both using the same kill switch | Accepted |
| [0052](0052-sleep-mode.md)                                        | Sleep mode: a schedule or "away until" applies safer limits (half risk, one trade, score +15, longer break), cannot be ended early, and only unusual alerts go out, with one wake-up summary | Accepted |
| [0053](0053-more-trades-from-the-same-reads.md)                   | More trades from the same reads: breakout ready trades no longer dropped, balance read retried, orders sized to free margin, 2.5 s lag limit, unfilled entries not counted, Bitcoin read hourly, budget kept for the market opens | Accepted |
| [0054](0054-two-step-sign-in.md)                                 | Two-step sign-in: password then a six-digit authenticator app code (TOTP), secret AES-GCM encrypted with TRADEPILOT_2FA_KEY (now TRADEPILOT_ENCRYPTION_KEY), each code once, 10 one-time recovery codes | Accepted |
| [0055](0055-performance-report-and-go-live-check.md)              | Performance report (win rate, expectancy, profit factor, drawdown, streaks, per instrument, discipline record) and a go-live readiness check computed by code from the testnet trades | Accepted |
| [0056](0056-trade-journal-notes.md)                               | Trade journal: a note and tags on any trade (trade_note, V32), read by the nightly review so the trader's observations become lessons for the AI | Accepted |
| [0057](0057-exchange-key-in-settings.md)                         | Delta key in Settings: saved AES-GCM encrypted (exchange_api_key, V33) with TRADEPILOT_ENCRYPTION_KEY (was TRADEPILOT_2FA_KEY), checked with Delta on save and rolled back if refused, used without a restart, .env as fallback | Accepted |
| [0058](0058-weekly-what-if-report.md)                             | Weekly "what if" report: the AI's finished calls replayed in R under other rules (traded or not, conviction, instrument, side, session, exit at Target 1 or 2), findings only with 8+ calls a side; Sunday 20:00 IST on Telegram, /debrief and /whatif, read by the nightly review | Accepted |
