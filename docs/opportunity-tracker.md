# Trading intelligence implementation tracker

[Frozen release scope](release-baseline.md) governs remaining acceptance. Historical “Done” labels describe delivery, not validated trading advantage. Registered windows remain unchanged.

## Q · Order-flow gate and recovery · Done

[Private historical comparison](../tools/decision-study/Q-flow.md) checks recorded vetoes against flat, matched signals and a single delayed price confirmation. ADR 0192 keeps live decision logic and prospective windows unchanged.

## P · Waiting-plan conversion · Done

[Private lifecycle diagnostic](../tools/decision-study/P-conversion.md) separates trigger claims, final checks, owner authorization and TESTNET fills. ADR 0191 covers incomplete paths, expiry and price alignment. No policy change.

## O · Waiting-plan selection · Done

[Private matched timing study](../tools/decision-study/O-watch.md) compares proposed plans with explicit declines using a common trend proxy. ADR 0190 limits the comparison to exposed history. No decision or execution changes.

## N · Automated research maintenance · Done

[Per-user macOS agent](../tools/input-coverage/README.md#n--automatic-maintenance-on-macos) runs the M repair, checks freshness and records a private heartbeat. No study evaluation or application startup.

## M · Research history maintenance · Done

[Local freshness check and repair](../tools/input-coverage/README.md#m--restore-missing-closed-research-history) covers elapsed price and funding slots. Source gaps remain explicit. No outcome inspection or scheduled trading changes.

## L · Research input coverage · Done

[Timestamp audit](../tools/input-coverage/README.md) checks B2/B5 historical dependencies and potential B/K funding gaps without reading outcomes. Original locks and evidence thresholds remain in effect.

## K · Forward sizing evidence · HOLD

[ADR 0189](adr/0189-forward-sizing.md) registers a fresh window for J. The [private assessment](../tools/strategy-evidence/README.md#section-k--prospective-assessment) opens on 8 July 2027 UTC. No interim outcome checks or automatic sizing changes.

## J1–J6 · Strategy effectiveness · HOLD

ADR 0188 covers account isolation, source attribution and a private historical comparison of default versus strategy-specific sizing. See [offline reproduction](../tools/strategy-evidence/README.md). The December trades are too few for the sizing comparison, so K uses a separate interval. No live promotion or paid reads.

## N1–N6 · Prospective ranking · HOLD

ADR 0108 and V61 freeze a role choice before entry, compare against sweep on identical windows and isolate account paper outcomes. No retrospective scoring of unranked observations. Hold until covered windows, sufficient changes, paper validation and independent study.

## P–R · Read efficiency and entry preparation

Concurrent manual reads share one in-flight analysis per symbol and service instance. AI Insights counts adjacent five-minute timed skips with matching reason and regime, plus decisions arriving a full bar late. Repeats cannot establish waste or causation. Scheduled trading decisions are unchanged.

Waiting plans → Prepare entries compares required approach pace with the sampled average since arming. Status alerts come first. The remaining ranking uses an extra adverse spread at entry plus 1.5× configured round-trip cost with unchanged stop and TP1, target floor and chase boundary. This conservative sensitivity can overlap spread already included in costs. Missing inputs do not rank. No order or settings changes. AI unavailability is counted separately from repeat judgments. HTTP 400 failures retain only a fixed diagnostic category when recognized. This does not repair provider failures. Signal (257), analysis (60) and frontend (380 tests and build) checks passed.

## Availability and judgment quality · HOLD

[Read-only diagnostics](../tools/forward-review/README.md) separate provider errors and subsequent verdicts, movement before and after costs, directional opportunities and paired AI versus sweep outcomes. The independent hourly grid and explicit coverage deficits prevent available slots from masquerading as full history. Fifteen Python tests and disposable PostgreSQL fixtures passed. No seal or policy changes.
## Rolling review · observation only

ADR 0107 extends the forward report with role and regime drift, matched recovery and account-scoped timing. Keep promotion on HOLD pending prospective evidence.

## I, J and L · HOLD

The [sealed evaluator](../tools/forward-review/README.md) now supports technical versus selector on future, frozen V61 picks. Missing picks and unresolved selected outcomes block review. Eleven offline tests and the disposable PostgreSQL fixture passed, including 4,032 synthetic slots. No real seal, forward result or strategy promotion.

[Prospective review](../tools/forward-review/README.md) pairs frozen roles, tests movement and recheck cohorts, and reports paper and exchange delay separately. No sealed forward win or approved switch. See ADR 0106.

## S–T · Regime replay and operational review · HOLD

[Validation guide](validation/adaptive-review/README.md) covers the chronological abstention comparison, coverage checks, private paper review and rollback. Candidate counts include pending observations and expose overlapping sample shortfalls. No live selection or automatic promotion.

## N7 · Reconciliation audit consistency

Reproduced a partial commit after rejecting the audit write in a disposable PostgreSQL test. Reconciler transitions now save together with their events. Verify rollback preserves PLACING and a subsequent retry records one fill. This does not repair historical records.

## G1–G4 structural walk · HOLD

[Chronological comparison](validation/structure-walk/README.md) evaluated continuation, liquidity reclaim and failed breaks with instrument-specific execution assumptions and dynamic price windows. All twelve monthly selections abstained. No order, signal admission, settings or risk changes.

## Selection and entry feasibility · HOLD

[ADR 0103 results](validation/entry-feasibility/README.md) compare room, next-open economics and both together. Only 27 of 11,642 normal-cost opportunities survived both checks. No policy qualified across periods. Offline only.

## Forward evidence · implemented

[ADR 0102](adr/0102-forward-evidence.md) adds V60, a forward-only collector and authenticated rolling reviews. Capture, isolation, gap handling and role outcomes tested on synthetic records. Real prospective results start only after deployment.

## Evidence terminal · rolling diagnostics

Expand Rolling review in Evidence to compare prior and recent points and wins by regime. Check coverage first. My execution timing separates paper activations and exchange opens. Optional report fields require the forward monitor API in PR #226. No promotion action.

## N review terminal · HOLD

[Selection review](validation/n-selection/README.md) covers ranked candidates, comparison windows and opt-in private proposals. Read-only until the user explicitly saves a proposal.

## Terminal design · UI review

[Dashboard and Markets previews](validation/terminal-design/README.md) use synthetic data. Shared navigation and quote inspection only. No trading policy change.

## E1

[Matched sweep timing](../tools/decision-study/sweep_timing.csv) · HOLD. Run python3 tools/decision-study/sweep_timing.py with ADR 0101 five-minute input on stdin (SHA256 1d538f1622c6548cdc14966f09efb9d02d03459b4bbcd4df321070802ca29646). September through partial December UTC including warm-up history. Strict prior 20 sweep. Enter next open, three-bar signal body midpoint limit with opening improvement, or second open after a favourable first close versus signal close. Exit at twelfth close. Gaps excluded, misses zero. Two taxed taker fees, one tick each leg, spread and hourly funding proxy at normal and 1.5x. Optimistic limit touches, overlapping observations and no stop or portfolio simulation. All 48 scenario means negative on 2,908 complete opportunities. Confirmation underperformed immediate on its retained signals in all 16 comparisons. Offline only.

## N7 · Restart validation

[Isolated drill](validation/n7/README.md) exercises an interrupted placement, owner enforcement, repeated reconciliation and protection loss. Keep production rollout on hold.

## M readiness · HOLD

[Validation and remaining gates](validation/ijl/README.md). Automated checks passed. Paper performance, operational soak and independent acceptance remain open.

## Cost attribution · offline diagnostic

[Paired replay ledger](validation/paired-replay/README.md#cost-attribution-on-the-original-trade-paths) separates fill costs and net results. Seven of eight baseline arms were negative gross. Investigate entry timing on matched opportunities before changing gates. Informational only. Runtime decisions, execution, risk and UI unchanged.

## E2

Shadow recovery · HOLD. Use the read-only roles.md pipeline with recovery.py instead of roles.py. Only explicit declines with a reconstructed sweep qualify. After a close against the first executable open require a separate close back beyond that open within four bars. Fill next open once, exit at original twelfth close, subtract supplied round-trip points. Misses score zero, incomplete paths excluded. Compare recovery and immediate per opportunity and per retained fill against staying flat at zero. No stop, portfolio or order simulation. Private evaluation limited by sparse history. No trading changes.

## Cost-sized limit pricing · HOLD

[Pricing attribution](../tools/decision-study/price-improvement.md) found favorable repricing in every scenario but no positive overall returns. Keep simulation offline.

## Halfway stop sensitivity · rejected

[Offline decision experiment](validation/halfway/README.md) changed stop timing on full replay paths. All 16 changed means remained negative. Preserve user controls. No runtime risk, execution or UI change.

## Paper adverse closes · shadow only

Optional precommitted pair and changed-exit counts add per-scenario hold reasons. Both scenarios must qualify for further review. No automatic promotion. PostgreSQL fixtures include a higher-mean, worse-drawdown case.

[Paper review](../tools/paper-evidence/README.md) compares the recorded result to exiting after two worsening closes. Repeated cost scenarios share a snapshot. Synthetic PostgreSQL checks only. Real forward evidence pending.

## B10 P0 · Reward attribution · IMPROVE

The funnel groups multiple independent limits under LOW_REWARD_TO_RISK. The read-only [reward study](../tools/decision-study/reward-study.md) separates chart room, swing stop, final ratio and fired TP1 minimum. Implemented in reward.sql and fire-window.sql. Tested against local PostgreSQL history under paired floor scenarios. Informational only. Decision, execution, risk settings and UI remain unchanged. Historical text precision and missing risk snapshots prevent performance claims. Next test price intervals in shadow mode.

## E3

Waiting plan reassessment · Instrument Live watch uses closed five-minute bars since the first full post-arm interval. Shows approach, retreat, fades, trigger-side closes and stop or target observations. Partial candles, expired plans and gaps cannot establish a path. OHLC cannot establish fills, cancellations or order within a candle. No model requests or trading changes.

## Opportunity generation quality · HOLD

[ADR 0101](validation/opportunity-quality/README.md) tested sweep quality, momentum, sustained breakouts, regime changes, movement relative to costs and local sessions. Breakout confirmation reduced losses in 12/12 comparisons, but delay helped only 2/12 retained cohorts. No promotion.

## Movement, higher frames and structural exits · HOLD

[ADR 0100 replay](validation/context-paths/README.md) found one positive combined-filter group on ten trades, negative under stress. Structural invalidation changed 104 normal-cost exits. No promotion.

## Advance warning · HOLD

[One-bar sweep watch](validation/sweep-watch/README.md) anticipated 84% of sweeps but only 17.3% of watches confirmed and every watched cohort lost after costs. No alerts or trades enabled.

## E4

Call efficiency · HOLD. Run tools/decision-study/call-audit.sql with psql -X -v ON_ERROR_STOP=1 and symbol, since and until variables like judgment-pairs.md. Evaluate the third closed five-minute read per UTC quarter after two unarmed declines with equal skip reason, unchanged regime, model and prompt version, and consecutive moves within 0.1%. Count recorded signals, armed recommendations, directional verdicts and missing judgments separately. Categories overlap. Recorded tokens and latency can be incomplete and do not imply savings. Retrospective source rows omit failed attempts. Plan linkage and model metadata are retrospective, so this cannot establish safe real-time suppression. Private results ruled out suppressing calls under this heuristic. No cadence changes.

## Technical candidate quality · HOLD

[Selection before portfolio gates](validation/candidate-quality/README.md) improved mean net R relative to rejected setups in 10 of 16 comparisons. Both groups lost to flat in all 16. No AI attribution or promotion.

## E5

Chart position supervision · Jump to recorded manager event candles and back to the latest candle. The execution monitor displays filled contracts, planned or actual entry, current stop, take-profit and last-price distances. Stale quotes, waiting entries or exiting positions suppress distances. A price crossing does not establish a fill. No order controls, risk changes or model calls added.

## Offline regime selection · HOLD

[0093 results](validation/regime-qualification/README.md) show all June candidates failed net expectancy. Selection and abstention implemented and replayed offline. No challenger trades, no performance claim. Execution, runtime decisions, risk and UI unchanged.

## A · Baseline on 17 December 2026

Master `3e46c9b28cd028c5dbd0e51eb15f5097b1881b29` through #165. Read the work log, development tracker, commercial readiness checklist, prior validation and relevant ADRs. No AGENTS.md found. The Sprint 01.1 findings describe an earlier revision. Later commits changed admission, settings, receipts, ownership, replay and protective exits. Do not assume those findings remain active without reproducing them.

CandleFeed → CandleIngestor and CandleCloseWatcher → DecisionPipeline. AiLedRead checks instrument coverage, time windows, budget, large candles, opening and news overrides. SetupPromptBuilder already requests multiple directional plans. The structured verdict can arm a persisted ready_trade. ReadyTradeWatcher compares mark (last as fallback) against the original side of the level. ReadyTradeBook handles expiry, stop first, chase and firing. ReadyTradeFirer produces a decision. PreTradeCheckRunner and the final admission fence apply effective settings, ownership, kill, exposure and risk checks before bracket placement. TradeManager and TradeReconciler handle stops, partials and settlement. Reports, replay, journal and the AI baseline are downstream consumers.

A quiet period can result from cadence, budget reservation, no setup, invalid output, cost floor, expiry, price gaps or admission vetoes. A trigger crossing does not establish a fill. Source inspection alone cannot assign lost expectancy to a particular gate. No authenticated history or exchange service was consulted. Record per-stage drop counts before tuning. The prompt's win-rate language is not statistical calibration.

| ID and priority | Feature and existing implementation | Gap and classification | Affected files and proposed change | Status, tests and validation | Outstanding risk |
|---|---|---|---|---|---|
| A1 P0 | Execution and settings, ADRs 0068–0077 | KEEP user control | ReadyTradeBook, PreTradeCheckRunner, DisciplineEngine, TradeManager. No execution changes. | Baseline checks below | Cross-server coordination is outside this batch |
| B1 P1 | Persisted AI map and tick watcher | IMPROVE visibility before entry | ReadyTradeView, ReadyTradeController. Expose crossing direction, adverse move boundary, costs and net TP1 R | Implemented locally, see checks below | Static costs cannot establish fills |
| B2 P1 | Multi-frame read-only radar, ADR-0086 | DEVELOP closed-bar context | MarketRadar, RadarReading, MarketRadarController. Prior-hour extremes, failed breaks and measured volatility | Implemented locally, see checks below | Context only, no validated predictive edge |
| B3 P1 | On-demand radar cache | FIX duplicate concurrent reads | MarketRadar. Coalesce same-market work within cache lifetime | Implemented locally, see checks below | Feed failures and stale snapshots |
| C1 P1 | Home and Markets | REFACTOR plan presentation | HomePage, ReadyTradesPanel, MarketRadarCard. Reuse a compact live watchlist with explicit unknown states | Validated locally, see C1 below | Network lag and snapshot age |
| B4 P2 | Existing strategy profiles, structured decisions, risk gates | IMPROVE calibration | AiLedRead, SetupPromptBuilder, DecisionPipeline. Measure duplicate reads and reasons before changing strategy | Deferred for controlled replay | Prompt edits could change real entries |
| D1 P2 | Existing map replay, AI baseline, strategy research and adoption | DEVELOP versioned, as-of opportunity outcomes | MapReplayEngine, research reports. Compare shadow results across sealed windows | Deferred | Selection bias and incomplete fills |

## Strategy Lab costs and timing · implemented

The bundled comparison links original cost attribution to the matching delay experiment for each strategy and filter combination. Matched means exclude unresolved pairs. Local metrics imports hide bundled evidence. Informational UI only. No changes to execution, selection, risk or live data.

## C3 P1 · Compare strategies · DEVELOP

StrategiesPage now presents both ADR-0092 arms side by side in StrategyComparison. The paired parser checks report structure, required slices and metric consistency. Local file selection stays in memory. The research verdict covers both windows and both cost scenarios even when the user is viewing just one slice. It cannot adopt a strategy. The bundled challenger failed.

Frontend check passed 310 tests including StrategyComparison.test. Isolated browser preview verified the bundled results, instrument, cost and regime selection and 360-pixel layout. The authenticated application was not started. This view accepts the specific ADR-0092 format and does not verify the provenance of local files. Next compare recorded inference latency with fallback and overlapping requests.

## Timing, recovery and time stops · HOLD

[ADR 0097 replay](validation/shadow-paths/README.md) found no consistently preferable entry time. Retry lost to flat in all 16 comparisons. Shorter exits reduced losses in 12 but remained negative. No live change.

## Matched partial exits and direction · HOLD

[Controls](validation/matched-controls/README.md) isolated early profit-taking and the opposite side. Neither achieved positive matched mean R in any arm. Test location and direction using only pre-entry information. Offline decision diagnostics only. No runtime risk, UI or execution change.

## D3 P1 · Paired strategy replay · DEVELOP

Existing StrategySearch selects candidates. [PairedReplay](validation/paired-replay/README.md) instead freezes a reference and challenger and checks both on the same historical data. Reuses SetupRules, RegimeLabeller, FastSimulator and SliceStats. Offline shadow decision improvement tested and rejected. PairedReplayTest verifies stability, side, gaps, duplicates and cutoff. PairedReplayCli and paired_metrics.py reproduced the scores. Neither arm showed positive expectancy. No UI, execution or risk changes. Next use independent research windows for new hypotheses, with portfolio limits and session-aware evaluation.

Gold and Bitcoin SCALP target points already default to 10 and 200 in application.yml. They are separate from the AI TP1 floor. No forced minimum trade count. Keep the existing chart library. Use 1m, derived 3m and 5m radar bars, with 15m, 1h and 4h context already used by the AI. Treat tick prices as monitoring data. Existing book, calendar, flow and macro inputs are conditional. No new OI, liquidations, funding, spot basis, DXY or yields are inferred from candles.

## One-bar entry delay · HOLD

[Matched replay](validation/entry-delay/README.md) shows mixed effects and negative delayed means. Offline timing diagnostic only. No changes to execution, risk, model decisions or UI. Collect actual latency evidence before attributing misses to inference.

## Entry location filter · rejected

[Closed-bar location study](validation/entry-location/README.md) replayed a midpoint rule with full daily and position controls. None of 24 filtered means were positive. Keep this rule offline. No live strategy, execution, risk or UI changes.

## B11 P1 · Fixed-target qualification · DEVELOP

Current chase distance alone does not check remaining reward. [ShadowEntryWindow](shadow-entry-window.md), ReadyTradeView and ReadyTradeController now compute a shadow limit using the active style. Signal and API checks passed. Read-only output and offline decision logic only. Live decisions, execution, risk and UI unchanged. Account clearance and fill simulation remain separate. No validated performance gain.

## Decision attribution in Evidence

Expand the AI comparison under any cohort to compare scored technical sweeps against AI declines, opposing decisions and other outcomes. Capture gaps appear only on the overall view. Requires #210 for diagnostics. Existing reports render without the new section. No change to live orders, risk or settings.

## Queue comparison by cost sensitivity

Optional Net R at 1.5× cost order compares fixed TP1 and stop at trigger. The estimate scales configured round-trip points on both outcomes and displays the signed distance to reward/risk parity. Only fresh unreached levels with valid costs, positive stressed reward and sufficient gross reward for the supplied configured floor enter the ranking. Unranked plans remain visible. Original order is the default. No fill prediction, trading, risk or configuration changes.

## K1–K7 · Review desk

Home links account state, exposure and investigation. Review desk joins the decision gate filter, forward report, missed plan outcomes, historical journal, risk center and synchronized strategy simulations. Journal notes use existing authenticated controls. The trade API lacks an immutable settings version and historical mode. The desk labels these unavailable. Order presence does not certify protection. No new execution or configuration controls.

## Instrument terminal · review

The instrument chart opens Compare using the selected candle bucket and up to 200 loaded reads. Compare shows recorded explanations, original levels, invalidation and paper status. Live watch keeps source thesis separate from current reads. Manage position retains the existing confirmation flow.

Evidence requires #208. Change the rolling window or cohort to inspect simulated outcomes and coverage. The latest 80 observations, account checks and paper outcomes stay across cohorts. A missing verdict is distinct from flat. Paper outcomes and prospective pairs have different populations. No live performance conclusion.

Informational and UI changes only. No change to trading decisions, execution, risk, settings or manual overrides.

## Instrument workspace and opportunity lifecycle · implemented

The chart shares a workspace with latest reasoning, armed levels, developing radar observations and on-demand recorded plans. Confirmation and order outcomes remain distinct. Entry misses require a linked event. Historical snapshots do not change live overlays. Unlinked observations are never matched by proximity.

## Running position workspace · implemented

Active positions show last-price gaps to recorded stop and take-profit. Suppress the strip during exits or after stale reads. A crossed level requires status verification and does not establish a fill. Frontend check passed 327 tests and production build.

Positions aligns execution levels, target milestones and decision navigation. Estimated P&L requires a fresh last price after entry. Manual close controls remain independent of quote freshness.

## Home waiting-plan comparison · implemented

Compare levels aligns trigger, stop, TP1, gap, estimated net R and expiry in the Home queue. Inspect expands one plan by ID. Quote warnings remain visible. No execution controls or polling changes.

Use original order, percentage distance to the trigger, or expiry. Only fresh untriggered quote observations receive proximity ranks. The progress meter uses arming and trigger prices, independent of side. These are sampled observations. No trigger, fill, risk approval or execution change is implied. Unit coverage includes crossed, stale, expired and invalid observations.

## C4 P1 · Fixed-target limits on waiting plans · IMPROVE

PlanWatch and PlanDetails now show B11's limiting constraint, fixed TP1 minimum and shadow boundary. A fresh sampled mark beyond the limit produces a warning. Quotes earlier than the plan cannot establish a crossing. Older responses still work. Frontend check passed 308 tests including long and short, inclusive boundary, stale pre-arm quote, missing costs and zero extension. No change to admission, risk or execution. Continuous-price estimates cannot guarantee fills or improved performance.

## Batch B1–B3 · 5e59f89

Waiting trades previously exposed prices without crossing direction or cost-adjusted distance. ReadyTradeController and ReadyTradeView add context. MarketRadar, RadarReading, HourRange and MarketRadarController add rolling structure without another feed. Concurrent same-symbol misses previously had separate lookup and insertion. They now share a refresh while fresh. Existing trigger admission, AI scheduling, account boundaries, settings and order paths remain unchanged. See [ADR-0089](adr/0089-opportunity-context.md).

Ran the backend offline Gradle build with --continue before and after, plus spotlessApply before the final build. Baseline XML reported 1,055 cases. Final build succeeded with 1,058 across 205 suites, zero failures, errors or skips. Gradle executed 19 tasks and retained 94 up-to-date tasks, so counts include reused results. App, API, signal, execution and backtest tests reran. Coverage includes SprintMigrationIT, JdbcReadyTradeRepositoryIT, PreTradeCheckRunner concurrency and veto tests, MapReplayEngineTest and DayReplayAsOfTest. No new migration.

ReadyTradeControllerTest covers a short retest at 4035 with 3 points cost and 0.56 estimated net R, plus a long retest without costs. HourRangeTest replays synthetic bars in both directions with rejection, two-sided sweep, inside, incomplete, duplicate and forming cases. MarketRadarTest requests one symbol 16 times in parallel plus once again, verifying one M1 and one M5 call in the cache window. This checks request counts only. No latency or model spend benchmark.

## Shadow review · Day Replay

Inspect chase skips by observed time, distinguish confirmed retests from incomplete evidence, and jump between skip and observation. The Shadow filter excludes later outcomes and hypothetical P&L. Existing full-day panels remain retrospective. Informational UI only, no change to risk approval, trade decisions or execution.

## Fallback request preparation · implemented

ClaudeSetupJudge renders the user message lazily after reservation and reuses it only for the synchronous fallback within that judgment. Model-specific options and budget accounting stay independent. Tests cover distinct context, disabled calls and retry on rendering failure. No response caching, reduction in model calls or demonstrated latency savings. No execution, risk, UI or strategy changes.

## Decision Observatory · recorded call timing

AI Insights now exposes the recorded duration via DecisionSummaryView and optional frontend field aiLatencyMillis. Inspect median, P95 (minimum 20 timings), timed signals versus skips and slowest first within the current list of up to 200 decisions. Missing or nonpositive durations are unscored. This is one recorded call per decision. Use AI_READ_V1 to investigate fallback and repeated attempts. Informational UI only. No extra queries per row, model calls, execution, risk or decision changes.

## B12 P1 · Model invocation attribution · IMPROVE

[Four roles](../tools/decision-study/roles.md) compare technical, AI, veto and advisory on the same local read history. Earliest eligible linked plans supply timing and management, with explicit fallback counts. Private normal and stressed runs completed. Insufficient advisory coverage for adoption.

Paired intervention mode compares technical, agreement-only and recorded AI policies on identical reads, including AI-only ideas. Isolated PostgreSQL assertions passed. Read-only paired and conviction studies ran on local operator history. Aggregates retained privately. No performance or policy claim.

Optional conviction report groups directional source judgments by numeric rating, model and prompt, including ideas without a sweep. Reports coverage and cost-adjusted one-hour direction. Synthetic SQL checks passed. Historical calibration pending.

[Recorded judgment pairs](../tools/decision-study/judgment-pairs.md) now score AI agreement, opposition and decline on an independent sweep benchmark. Disposable PostgreSQL fixture passed. Historical attribution pending authorized local data access.

Offline AI_READ_V1 timing now separates single and fallback paths on unique and repeated candles. Three fixture tests passed. Real request savings remain unmeasured.

An analysis row may hide a strong-model failure followed by a successful standard call. ClaudeSetupJudge now emits one bounded AI_READ_V1 event per returned judgment. JudgeTrace records each adapter call independently. The [offline summary](../tools/decision-study/ai-reads.md) separates fallback attempts, repeated log lines and repeated same-candle decisions. Java analysis and signal checks and two offline summary tests passed. No model traffic was generated for validation. This changes diagnostics only. Historical logs cannot be backfilled and actual latency savings are unproven. Review new evidence before any suppression or scheduling change.

## Batch C1 · ed2ac5b

HomePage and PlanWatch separate observations from execution, show quote quality and net R, and expose plan details on demand. ReadyTradesPanel and InstrumentDetailPage share the explanation and suppress stale overlays. MarketRadarCard and RangeStrip place the close against prior extremes. Updated insightsTypes, types, chartLevels and its test. Additive types allow older responses.

Ran npm run check on baseline and final frontend. Prettier, oxlint, Vitest and production build passed. Baseline 301 tests, final 305. PlanWatch.test.tsx exercises mark precedence, last fallback, stale and disconnected quotes, expiry, stop and trigger observations, missing history and historical close warnings. Component tests use a simulated DOM. Manual responsive visual QA and authenticated streaming remain unverified.

## Remaining work and next batch

First extend as-of replay with a per-plan timeline of expiry, invalidation, chase rejection and admission outcomes. Verify recorded history coverage, market-specific costs and tick rounding before comparing missed entries with alternative retest paths. Keep recovery shadow-only. Include both directions and sealed holdout windows. Measure time to decision and duplicate model reads separately. No evidence yet of increased opportunity capture or profitability.

Further work includes calibrated regime and strategy comparisons, the wider terminal design system and navigation, Decision Observatory, Risk Center and Stage D analytics. No account connection, exchange change, order submission or paper performance trial. Owner approval is required before live behavior changes and before opening a PR.

## Batch 2a · B5 P1 · DEVELOP · Local checks passed

Master 242950aad1cceca4b44d7819258277204b548bc4 includes #166. GitHub merged #167 into backend/opportunity-context after #166, so the frontend baseline here excludes its four tests. Reconcile the frontend before integration sign-off.

DayReplay, DayReplayService and ShadowRetest distinguish recorded skipped jumps from ordinary expiry. DayReplayPage and dayReplayTypes show the first decisive observation when the clock reaches it. Existing full-day hypothetical scoring and actual execution are unchanged. See [ADR-0090](adr/0090-shadow-retest.md).

Offline Gradle backtest check and API tests passed with 104 and 64 cases respectively. ShadowRetestTest and DayReplayAsOfTest cover directional retests, missing and duplicate minutes, expiry, stop precedence, ambiguity and as-of removal. Frontend npm run check passed with 302 cases including DayReplayPage.test.tsx seeking forward and rewinding. No full backend build or authenticated browser run for this increment.

The legacy reason is text. Unknown formats remain unclassified. No fill, profitability, funding, revised entry or historical risk approval is inferred. Next audit historical decision and effective risk snapshots for independent qualification before modelling recovery. Broader rejection attribution remains pending.

## Product direction and Batch 2b · 17 December 2026

Optimize sustainable net outcomes, decision quality and controlled opportunity capture across Gold and Bitcoin. Preserve manual settings and exposure limits. The application already has regime classification, strategy research, adoption, playbooks, prechecks, trade management and replay. Extend those components. See [ADR-0091](adr/0091-retest-study.md) for the gate map and evidence requirements.

| ID / priority | Existing behavior and gap | Classification and affected files | Implemented | Validated | Performance evidence and risk |
|---|---|---|---|---|---|
| B6 P0 | Funnel stage totals cannot trace individual cohorts | IMPROVE information in tools/decision-study | Read-only path, repeat read and replacement studies | Eight-path PostgreSQL fixture, three local aggregate studies | Historical attribution only. Missing attempts, policy changes and incomplete minute history restrict inference. |
| B7 P1 | Existing skip and RegimeLabeller lack a paired recovery rule | DEVELOP shadow decisions in RetestStudy | Versioned, direction-aware stable regime selection, conflict rejection, target room and cost tests | RetestStudyTest with simulated labels and prices | No historical chase cohort in the observed window. No proven advantage. |
| B8 P0 | Independent risk clearance cannot be inferred from plan geometry | KEEP live risk, DEVELOP research vetoes in RetestStudy | Exact observation and plan match, loss cap and missing-clearance veto | Synthetic blocked and permitted scenarios | Point-in-time portfolio clearance source remains unavailable. |
| B9 P1 | Simulated execution must account for cost, gaps and missing outcomes | REUSE FastSimulator and CostModel | Offline next-open execution only | Target, stop-first, stress, gap and truncated fixtures | No live execution changes or validated fill advantage. |
| C2 P1 | Full-day plan list lacked direct event navigation | REFACTOR DayReplayPage, DayReplayPage.test | Status filters, evidence disclosure and pause/seek to arm or end | Component navigation and rewind tests | Manual visual QA outstanding. |
| D2 P1 | Existing research holdouts and playbooks need paired monitoring | IMPROVE RegimeLabeller, PlaybookResult, research reports | Pending frozen cohort manifests and version scorecards | Pending | Selection bias, sparse samples and switching instability. |

Backtest check passed with 108 cases. Standalone frontend check passed 303 tests and a local combined check with #168 passed 307, including formatting, lint and build. No full application build in this batch. Account-specific results stay local.

On 19 December the correction brings #170 to master after its original base branch was already merged. B10, B11 and D3 above supersede the earlier research plan. No improvement in trading outcomes has been demonstrated.

## Entry excursions and target economics · measured

[ADR 0094 replay](validation/entry-excursions/README.md) bounds intrabar movement and separates target coverage from overall net results. All 190 simulated target fills covered costs across overlapping arms. Investigate halfway protection separately. No production decision, risk, execution or UI changes.

## Regime direction and trend reclaim · HOLD

[ADR 0095 replay](validation/regime-direction/README.md) separates directional accuracy from net-positive fixed holds and tests a trend replacement. Sparse trend entries and negative net means rule out adoption. Range-only paths outperformed the candidate for Bitcoin. No live decision, execution, risk or UI change.

## Instrument-specific entry qualification · HOLD

[Gold and Bitcoin comparison](validation/instrument-playbooks/README.md) evaluated range room and breakout quality on separate regime baselines. All 12 candidate means were negative including December. Offline decision research only. No live gate, risk, execution or UI changes.

## H1–H5 AI contribution · shadow only

[ADR 0105](adr/0105-ai-contribution.md) adds authenticated direct and fired-plan check attribution per source verdict and trading mode. Conviction bands, reassessment and decline outcomes use the existing overall, session and regime partitions per instrument. Unrated legacy predictions retain their original evidence. No activation or empirical performance claim. Caller-specific outcomes never enter the shared ledger.

## G5 forward evidence health

Evidence displays the latest completed candle, capture and frozen AI verdict across the rolling window. A ten-minute delay flags missing bars before capture lag. Pending outcomes are split at one and two hours. The source breakdown uses current linked records matched on decision, instrument, 5m and candle time for missing verdicts only. Recorded MARKET_CLOSED includes weekend pauses. It cannot establish current market status. An absent link does not prove no later decision. A pair count alone is insufficient for promotion. Read-only, no settings or execution changes.

## Forward evidence coverage and AI attribution

Report every five-minute slot missing after the first observed entry in the rolling window through the last completed capture window. Include an already frozen next entry. Empty windows have unknown coverage. Unobserved slots can reflect market closures or missing history and are distinct from holes in a captured outcome. Only overall coverage can count these slots. Overdue counts unresolved observations two hours after entry, past the normal retry window.

Count absent verdicts, explicit declines and directional calls on all captures. For scored pairs only, partition into both flat, AI only, technical declined by AI, aligned and opposed. Report technical winners and losers and mean AI minus technical net points at both cost levels. These are overlapping hypothetical opportunities, not executed trades. Positive delta favours AI. Negative delta favours technical. Inspect coverage independently before accepting any REVIEW_ONLY result. No strategy, promotion, execution or risk changes.

## UI-2 through UI-8 · Workspace review

Home prioritizes plans needing a status check, then the nearest fresh gap. Decisions and waiting plans show counts from the loaded selection. These displays do not rank candidates for execution, change risk policy or add forward evidence. Existing holds remain in force. See the [review gallery](validation/workspace-suite/README.md).

## Frozen selection attribution · HOLD

Review desk → Opportunity selection → Selection drivers. Route deltas reconcile to ranked minus sweep totals for each existing trial. Rechecks split by resolution state and elapsed five-minute slots. Watch confirmations stay flat. Alternative rows compare the frozen choice to the recorded result of each unselected candidate, including eligible runners-up. A single entry can contribute multiple alternatives. Missing alternatives are counted without imputing a return. Skipped winners and avoided losses count directional alternatives against flat selections only. These are overlapping simulated observations, with no new promotion criterion or live effect.

Synthetic regression coverage includes embargo boundaries, hourly sampling, stress reversals, missing rechecks and multiple rejection reasons. The backtest module passed 173 tests and Spotless after integrating master 52bfba7. Frontend check passed 377 tests, formatting, lint and production build.

## Provider reliability · ADR 0115

Local validation and scoped rejection pauses are separate from market declines. Missing historical provider details cannot be reconstructed. The SDK loopback fixture used a dummy key. Analysis passed 64 tests and frontend check passed 383 tests and the production build. No provider generation, trading decision relaxation or exchange use.

## Integrated check of #250–252

Paper tracking and target maturity now respect the selected holding chart. Entry deadlines stay on the decision chart. Running orders remain visible across history filters. Keep selection on HOLD pending fresh typed outcomes and account paper evidence. No changes to order placement, risk or routing.

## Decision audit · ADR 0174 · shadow only · promotion on hold

- P0.1–5 — Distinguish absent prices, absent decisions and late reads. Replay a confirmed continuation after a skip or selected plan veto, invalidate the opposite direction in shadow and measure net results after friction.
- P1.1–5 — Use instrument-specific distances and costs, multi-close watches, strategy and regime breakdowns, signal-to-fill drift, excursions and the next three full bars after exit. Historical grouping does not change strategy routing.
- P2.1–5 — Compare the same market path with the recorded skip. The companion Insights change presents candle paths, decision timing, closed-trade costs, expectancy, drawdown and coverage. Coverage alone cannot certify execution readiness.
- Reuses the existing plan triggers, second look, slower model schedule, account separation and trade pages. No second scheduler for model calls, retries or orders. See [validation](validation/decision-audit/README.md).

## A2, A5, A4, A3 and A1 · ADR 0176

[Private study](../tools/decision-study/entry-evidence.md) implemented and run. Hold all rule changes. Resting orders are excluded from latency. The timing comparison remains exploratory. Score-only vetoes were too sparse, delayed entries skipped many opportunities, and the stressed payoff filter could eliminate an entire market. Keep alerts observational. A6 requires fresh testnet days.

## A6 · forward comparison · HOLD

Read-only comparison implemented in the [entry study](../tools/decision-study/entry-evidence.md). Fixed 60-day window from 2026-12-31 IST, single evaluation 2027-03-08 IST after seven days for outcomes. No prospective results at registration. Separate actual testnet skip comparisons from hypothetical entry paths and rejected ideas. Manual re-evaluation and independent review are required. No deployment authority.

## B1 · measurement only · ADR 0177

Registered three rules before outcomes in 64157be7. B1 tests hourly and four-hour agreement with daily direction in two markets. B4 and B3 follow in separate reviews. No live gate or A6 rule changed. See [measurement notes](../tools/decision-study/B1.md).

## B4 · measurement only · ADR 0177

[Bitcoin paired target comparison](../tools/decision-study/B4.md). No changes to target settings or execution.

## B3 · measurement only · ADR 0177

[Gold pullback comparison](../tools/decision-study/B3.md). Three candidate rules, four market tests and five market/exit series including the B4 comparator. B2, B5 and B6 remain deferred.

## B2 · offline only · ADR 0178

[Failed extremes](../tools/decision-study/B2.md) remain unproven. B5 and B6 were subsequently authorized. B2 and B5 share a prospective window from 4 January through 2 May 2027 UTC. Prior B1 dates remain exploratory for these new rules.

## B5 · offline only · ADR 0178

[Cost-adjusted six-hour rank](../tools/decision-study/B5.md) lagged matched random entries in both historical replays. Hold all production changes. No new variant selected.

## B6 · offline preparation · HOLD

[Historical integration report](../tools/decision-study/B6.md) covers 687 recorded AI rows. The five features are computed before joining the verdict. B6 adds no new entry rule. No candidate qualified for live integration. Fresh B2/B5 validation is still pending.

## Section C · ADR 0179 · measurement only

[C1 rejection audit](../tools/decision-study/C1.md) separates original declines, waiting plans and recorded gates. Preserve manual controls and existing A6/B windows.

### C2 · HOLD

[Recorded structure replay](../tools/decision-study/C2.md) yielded only six matching declines. No trading recommendation.

### C3 · HOLD

[Room after costs](../tools/decision-study/C3.md) reconciles the six C2 paths and separates nearby price levels from first targets. Any follow-up on level reliability needs a new registered sample. No rule changes proposed.

## D4 · ADR 0180 · HOLD

[Stored call calibration](../tools/decision-study/D4.md) reuses the production scorer. Neither market clears the day and accuracy checks. D3 remains conditional on D5.

## D1 and D5 · D2 descriptive · D6 checks · HOLD

[All 525 C1 blocks](../tools/decision-study/D1-D5.md) reconciled. No continuation or call screen passed. D3 not triggered. No additional variants or trading changes.

## Section E · ADR 0181 · diagnosis only

[Accepted AI trades](../tools/decision-study/E-accepted.md) use the actual owner check and TESTNET fills. Score variation is sparse. Account outcomes remain private. No score or stop changes.

### E3 and E4 · HOLD

[Management diagnostics](../tools/decision-study/E-management.md) compare original levels on identical paths. Missing shifts and partial exits limit coverage. No rule changes or claim of improvement.

## F1–F3 · ADR 0182 · HOLD

[Risk diagnostics](../tools/decision-study/F-risk.md) distinguish decision-time geometry, stop observation uncertainty and pre-order invalidation. Private outcomes remain local. No threshold tuning or live controls.

### F4–F6 · Exit timing

[Offline paired comparison](../tools/decision-study/F-retention.md) found incomplete historical alignment and a cost to winners. Keep both rules offline. Forward evidence pending until 10 May 2027 UTC under ADR 0182.

### Matched entry timing

[ADR 0183](adr/0183-matched-entry.md) records the private timing and cost diagnostic. Historical analysis only. No execution change.

### Paired direction comparison

[ADR 0184](adr/0184-paired-direction.md) holds entry timing fixed for an offline direction benchmark. Private output only.

### G0 · Private request verification

[ADR 0185](adr/0185-private-setup-replay.md) preserves future setup questions for offline comparison. Coverage starts after deployment. G1 and G4 (asking the AI saved questions again) are dropped: Naveen decided on 30 December 2026 not to pay for them. Use only evidence that is already recorded.

### H1–H6 · Operational review

[Controls and execution audit](validation/section-h/README.md) covers setting refreshes, overlapping checks, execution costs and management evidence. Client corrections only. Historical spread is unavailable. No trading rule or fixed study changed.

### I1 · Quote evidence

[ADR 0187](adr/0187-execution-evidence.md) captures same-venue book observations from existing messages. Coverage begins after V85 and application deployment. No trading gate consumes it.

### I2–I6 · Private lifecycle review

[Execution evidence](../tools/execution-evidence/README.md) distinguishes submission from fill observation, measures costs where coverage permits and checks reconciled outcomes and profit retention. Quote-dependent results require new observations after deployment. No policy promotion.

### J1–J2 · Strategy results

[ADR 0188](adr/0188-strategy-effectiveness.md) scopes adopted-strategy totals to the adoption owner and venue. Synthetic coverage includes prior activations and shared decisions. No trial or execution change.
