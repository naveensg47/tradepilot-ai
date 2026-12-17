# Trading intelligence implementation tracker

## A · Baseline on 17 December 2026

Master `3e46c9b28cd028c5dbd0e51eb15f5097b1881b29` through #165. Read the work log, development tracker, commercial readiness checklist, prior validation and relevant ADRs. No AGENTS.md found. The Sprint 01.1 findings describe an earlier revision. Later commits changed admission, settings, receipts, ownership, replay and protective exits. Do not assume those findings remain active without reproducing them.

CandleFeed → CandleIngestor and CandleCloseWatcher → DecisionPipeline. AiLedRead checks instrument coverage, time windows, budget, large candles, opening and news overrides. SetupPromptBuilder already requests multiple directional plans. The structured verdict can arm a persisted ready_trade. ReadyTradeWatcher compares mark (last as fallback) against the original side of the level. ReadyTradeBook handles expiry, stop first, chase and firing. ReadyTradeFirer produces a decision. PreTradeCheckRunner and the final admission fence apply effective settings, ownership, kill, exposure and risk checks before bracket placement. TradeManager and TradeReconciler handle stops, partials and settlement. Reports, replay, journal and the AI baseline are downstream consumers.

A quiet period can result from cadence, budget reservation, no setup, invalid output, cost floor, expiry, price gaps or admission vetoes. A trigger crossing does not establish a fill. Source inspection alone cannot assign lost expectancy to a particular gate. No authenticated history or exchange service was consulted. Record per-stage drop counts before tuning. The prompt's win-rate language is not statistical calibration.

| ID and priority | Feature and existing implementation | Gap and classification | Affected files and proposed change | Status, tests and validation | Outstanding risk |
|---|---|---|---|---|---|
| A1 P0 | Execution and settings, ADRs 0068–0077 | KEEP user control | ReadyTradeBook, PreTradeCheckRunner, DisciplineEngine, TradeManager. No execution changes. | Baseline checks below | Cross-server coordination is outside this batch |
| B1 P1 | Persisted AI map and tick watcher | IMPROVE visibility before entry | ReadyTradeView, ReadyTradeController. Expose crossing direction, adverse move boundary, costs and net TP1 R | Planned | Static costs cannot establish fills |
| B2 P1 | Multi-frame read-only radar, ADR-0086 | DEVELOP closed-bar context | MarketRadar, RadarReading, MarketRadarController. Prior-hour extremes, failed breaks and measured volatility | Planned | Context only, no validated predictive edge |
| B3 P1 | On-demand radar cache | FIX duplicate concurrent reads | MarketRadar. Coalesce same-market work within cache lifetime | Planned | Feed failures and stale snapshots |
| C1 P1 | Home and Markets | REFACTOR plan presentation | HomePage, ReadyTradesPanel, MarketRadarCard. Reuse a compact live watchlist with explicit unknown states | Planned | Network lag and snapshot age |
| B4 P2 | Existing strategy profiles, structured decisions, risk gates | IMPROVE calibration | AiLedRead, SetupPromptBuilder, DecisionPipeline. Measure duplicate reads and reasons before changing strategy | Deferred for controlled replay | Prompt edits could change real entries |
| D1 P2 | Existing map replay, AI baseline, strategy research and adoption | DEVELOP versioned, as-of opportunity outcomes | MapReplayEngine, research reports. Compare shadow results across sealed windows | Deferred | Selection bias and incomplete fills |

Gold and Bitcoin SCALP target points already default to 10 and 200 in application.yml. They are separate from the AI TP1 floor. No forced minimum trade count. Keep the existing chart library. Use 1m, derived 3m and 5m radar bars, with 15m, 1h and 4h context already used by the AI. Treat tick prices as monitoring data. Existing book, calendar, flow and macro inputs are conditional. No new OI, liquidations, funding, spot basis, DXY or yields are inferred from candles.
