# TradePilot AI release baseline

Candidate [68502f27](https://github.com/naveensg47/tradepilot-ai/commit/68502f276f17197d8d3c4ef264e7e6dcf1933763) · 1 January 2027 · owner and merge authority: Naveen.

## Milestone 1 — frozen scope

This is the implementation baseline for the **Advanced Trading Intelligence & UI Transformation** brief (§§1–16), its **Ultimate Product Objective** supplement and the [illustrated requirements tracker](development-tracker.md). The latter preserves the scope assumptions for the unavailable Phase 6 CSV. The [opportunity tracker](opportunity-tracker.md) records historical investigations. Its repeated section letters belong to different initiatives. Use the FIN identifiers below for outstanding acceptance only.

The release objective is autonomous, cost-aware selection and safe management of Gold and Bitcoin derivatives. No trade quota. Preserve configured risk, manual selections, venue authority, ADR-0067 and sealed evaluation windows. No strategy promotion, account changes or deployment is authorized by this baseline. The review freezes scope for this candidate, subject to Naveen's approval.

### Implementation disposition

Built means present in the candidate. Partial means a named acceptance gap remains. Deferred means outside this release. Unproven means the outcome has no accepted demonstration here. Merged code alone does not establish an outcome.

| Source and capability | Disposition and existing implementation | Boundary or acceptance item |
| --- | --- | --- |
| §§1–2, 13–16 · application lifecycle, sequencing, engineering and evidence | Built · R00, IR-01–20, R01–18, U01–15. Follow marketdata → analysis/context → signal → risk → execution → reconciliation → journal. R18 landed through #253. | FIN-01/02. IR-11 wording and trigger deduplication shipped. Separate persisted detection, request, decision, veto, submit and fill provenance remains partial under FIN-05. |
| §3 · market intelligence | Partial · analysis, context, marketdata and signal cover swing/level structure, breakouts, sweeps, volatility, tick and multi-frame context, sessions, news, dollar index, US yields, funding, open interest and flow. | No verified comprehensive order-block, fair-value-gap, premium/discount, supply/demand, liquidation-stream or spot/perpetual divergence coverage. Defer these additions. Do not infer decision quality from indicator count. |
| §3 and supplement · regime engine | Built · RegimeClassifier, regime stability settings, playbook labels and chaotic-market stand-aside logic. | Regime advantage and transition quality unproven. FIN-04/08. |
| Supplement · multi-strategy library | Partial · research search, versioned adoption, adopted runner, rule and AI paths, playbooks and shared admission. | FIN-04. Verify eligibility, inputs, side, invalidation, risk, version and attribution for each approved strategy, including concurrent candidates. |
| Supplement · adaptive selection and champion/challenger | Partial · StrategyHealthService, StrategyTrialService, AdoptionService, paired replay, paper and shadow comparisons. ADR-0067 adaptation defaults on. Manual picks have different replacement rules. | FIN-04/05. A practice period is not proof of superiority. Cross-family ranking, switching stability, rollback and forward advantage remain unaccepted. |
| §4 · predictive radar | Partial · MarketRadar, opening ranges, ready trades, waiting plans, trigger and expiry handling, OpportunityQueue. | FIN-05/06. Verify linked IDs, regime, strategy, quality, evidence for/against, entry zone, trigger, prices, costs, expiry, invalidation, state and settings version. Earlier identification unproven. |
| §5 · AI decisions | Partial · structured decisions, live analysis, in-flight deduplication, scenario plans, timing, budgets and saved inputs. | FIN-05/08. Verify wait conditions versus risk vetoes and changed evidence. Lower latency, fewer redundant calls, direction and benefit of lessons unproven. Paid repeats parked. |
| §§6, 10 · missed entries and rejection analysis | Partial · second look, re-entry after stop-out, ShadowRetest, replay, funnel and private lifecycle tools. | FIN-06/08. A historical retest does not establish an executable fill. Keep unvalidated recovery inactive. Distinguish legitimate risk blocks, failures, possible misses and unknown outcomes. |
| §7 · small moves | Partial · cost floors, sizing, research styles and instrument-specific eligibility. Gold 8–10 point candidates exist. Bitcoin 200-point research candidates remain separate from the operational intraday/swing default under ADR-0193. | FIN-07. No automatic Bitcoin scalp reactivation or assumption that a target covers fees, spread, slippage and funding. Micro/momentum/adaptive variants are not separately certified. |
| §8 · automated execution and management | Built core · BracketOrderPlacer, TradeManager, StopRestorer and TradeReconciler handle long/short orders, protection, partials, break-even, trailing, timed and manual exits. | FIN-02/08. Comprehensive momentum-exhaustion, structural invalidation and excursion attribution remain partial. No new exit policy. |
| §9 · independent risk and account safety | Built core · owner fences, private reviews, effective/pending settings, discipline, cap, sizing, overrides, kill and venue selection. | FIN-02/03. Emergency verification is point-in-time. Existing user limits must survive upgrades. |
| §§10–11 · performance and learning | Partial · journal, scorecard, cost accounting, missed outcomes, comparisons, replay and private learning feedback. | FIN-08. Verify net expectancy, profit factor, win/loss sizes, drawdown, risk adjustment, conversion, delay and execution quality across instrument, side, strategy, session and regime. No positive edge asserted. |
| §12 · terminal | Built surfaces · Home, Markets/Instrument, radar and plans, Insights/DecisionDetail, Reports, Strategies, Positions/Trade, Discipline/Panic and DayReplay. Includes account selection, settings and alerts. | FIN-09. Interactive accessibility, overlays, responsiveness, mode labels and degraded states require product acceptance. |
| Later owner directions · #392–394 | Built separately · broker workspace selection, V86 paper index suggestions and three index tabs. Swing suggestions only. | ADR-0195–0197. Nifty/Sensex are paper-only. No Kite orders, paid feed or cross-broker balance aggregation in scope. |
| R19 and other expansion | Deferred · commercial operation, new providers, dashboards, strategies, architecture rewrite and new studies. | Separate owner decision required to reopen. |

### Single remaining acceptance backlog

The existing [development tracker](development-tracker.md) supplies item-level delivery references. An item can close through existing evidence or an explicit owner-accepted limitation. Only a demonstrated release blocker should reopen implementation. A safety failure must be resolved and retested before safety sign-off.

| ID | Priority / milestone | Stop condition |
| --- | --- | --- |
| FIN-01 | P0 / M1 | Baseline pinned, historical status corrected, each requirement classified and outstanding work bounded here. Complete for review. |
| FIN-02 | P0 / M2 | Integrated suites pass with no unexplained regressions, duplicate submissions, false closure confirmations or unsafe admission in exercised scenarios. See evidence below. |
| FIN-03 | P0 / M2 | Verify owner, venue, activation and readiness semantics in code and fixtures. Actual deployment configuration belongs to FIN-10. |
| FIN-04 | P1 / M3 | Trace a selected, rejected, switched and manually pinned strategy through eligibility, observation minimum, evidence, trial, promotion authority and rollback. Record any unsupported path explicitly. |
| FIN-05 | P1 / M3 | Trace an accepted and a declined opportunity through the decision and settings versions, reason, timing and outcome. Distinguish suggested AI reads from actual requests. |
| FIN-06 | P1 / M3 | Verify shadow recovery checks thesis, extension, remaining time, revised entry/stop/target, costs and current risk. Leave it inactive if unsupported. |
| FIN-07 | P1 / M3 | Compare AI and adopted paths for both sides and markets against the same effective costs, liquidity, sizing and restrictions. Preserve manual limits. |
| FIN-08 | P1 / M3 and M5 | Confirm comparable attribution and explicit missing-data labels. Evaluate only existing registered outcomes at maturity. Negative or insufficient evidence closes the decision without promotion. |
| FIN-09 | P1 / M4 | Owner walkthrough of U01–15 on phone and desktop. Include session switching, protective coverage, stale/disconnected states, charts, risk, emergency controls, keyboard access and separation of actual and simulated results. |
| FIN-10 | P0 / M5 | Verify runtime owner and venue, backup and restore, startup reconciliation, alert routing, outage response and rollback. Require explicit owner decision on GO, restricted GO, HOLD or NO-GO. |

Keep A6 sealed until 8 March 2027 IST, B2/B5 until 4 May UTC, F6 until 10 May UTC and K until 8 July UTC (ADR-0194). The calendar does not prove sample sufficiency. No new experiment or interim outcome review is part of either milestone.

## Milestone 3 — decision history and result attribution

**FIN-05 · historical settings unavailable.** On master 7e01a24e plus these UI changes, App.test.tsx opens synthetic decision 7 (signal) and 6 (chaotic regime skip). Follow candle and decision time → decision ID, reason and strategy where recorded → instructions version and AI call evidence → account section for the order and separate practice outcome. The skipped decision shows the rule explanation without an account fill. Opening-bell suggestions alone prove no request. A local budget block, provider rejection and failed attempt are distinct. Duration covers the recorded attempt only. The detail response supplies neither a complete effective settings revision nor every request and execution timestamp. Never substitute current settings or infer end-to-end latency.

**FIN-08 · limited comparison.** Use the same selected account and period for closed Delta trades. Reconcile instrument counts and net totals, plus wins for side and market regime. Instrument rows supply a rounded rate rather than a win count. These checks cannot detect offsetting attribution errors. Flag incomplete fees, missing splits and unrecorded regimes. No strategy or session split in this response. The separate what-if session results use calls in R and cannot substitute for filled trades. Do not pool practice, replay or fixed-rule results with AI calls to claim an advantage. Leave registered outcomes sealed until the Milestone 5 maturity check. No promotion on insufficient or negative evidence.

## Milestone 2 — integrated safety acceptance

### Tested boundaries

The test target includes #388–391 and Claude's history fallback for a conflicting entry identity. The same target contains #392–394. This is repository-level safety verification with synthetic accounts, mocked exchange responses, local HTTP fixtures and isolated databases. No production data, real credentials, paid AI calls, sealed results or broker submissions were required.

| Acceptance area | Direct evidence from the run | Scope of the check |
| --- | --- | --- |
| Identity and isolation | AuthFlowIT, TwoFactorFlowIT, ExchangeKeyFlowIT, PrivateReEntryIT, TradeReviewIT, SessionApp.test.tsx, api/http.test.ts | Signup, token reuse/logout, private context, delayed account responses and cache boundaries. |
| Authorization and venue | ExchangeOwnerCheckTest, TradingAccountServiceTest, ExchangeVenueServiceTest, DeltaVenueRoutingTest, TradeFlowIT | Wrong/absent owner, stale account mode, credentials, testnet default, switching with exposure, host routing and disabled live capability. |
| Effective risk | DisciplineFlowIT, DisciplineSettingsServiceTest, PositionSizerTest, GoodDayPersistenceIT | Tighter and pending settings, good-day races, sizing and limits. |
| Admission and duplicates | SharedRiskLedgerIT, PreTradeCheckRunnerConcurrencyTest, BracketOrderPlacerTest, DeltaExchangeGatewayTest | Concurrent markets, database uniqueness, final fence, stale approvals, lost acknowledgements and no blind order retry. |
| Position protection | TradeManagerTest, StopRestorerTest, TradeManagerRealMarketTest | Manual and automated paths, partials, swing edits, break-even, split and restored stops, bare acknowledgements and quote outages. |
| Reconciliation | TradeReconcilerTest | Duplicate exit pricing, conflicting order ID and history fallback, waiting exposure, orphan stops, failed reads and clean-snapshot recovery. |
| Emergency controls | KillSwitchTest, TradeManagerTest, PanicConfirmationsTest | Late fills, partial closure, final read failure, retention of protection, pending edits and confirmation. Acknowledgement alone must never imply flat. |
| Restart and outages | RestartDrillIT, ReconnectBackoffTest, DeltaExchangeGatewayTest | Fresh JVMs, interrupted acknowledgement, rehydration and failed reads. Short automated drill, no sustained venue outage or production failover claim. |
| API and broker separation | API controller tests, authenticated application flows, IndexSuggestionIT and indexes module | Local contracts and persistence. No external Postman run against user accounts or brokerage certification. |
| Database upgrade | SprintMigrationIT, SchemaDocumentationIT and application integration contexts | Real Flyway migrations on disposable TimescaleDB, seeded V36 → V41 → latest. Existing account, settings and trade/history snapshot checks, plus fresh schema. No production backup restoration. |

IR-20 inventory: 68 distinct Flyway scripts through V86. The only gaps are V37–40, V47–59 and V68, matching the burned versions in the work log. The next free numbers remain V87 and ADR-0198.

### Activation boundary

FIN-03 checks code and fixtures. Paper mode and testnet venue are distinct. The owner can select LIVE subject to credentials, open-trade checks and the server capability. The server capability defaults to enabled in application.yml (ADR-0109). The selected deployment venue and keys were not inspected or changed.

GoLiveGate evaluates the readiness report separately. The default criteria are 28 testnet days, 50 closed trades, positive expectancy, drawdown within 10%, no trades past a safety rule and 14 days without reconciliation mismatches. NOT_MEASURED checks may be excluded, including the single-backtest comparison. A green report neither activates live trading nor guarantees the account switch is blocked when the report is red. Preserve owner authority. For FIN-10 verify the actual host, server flag, key ownership, venue, open orders and signed positions independently before any deployment decision.

### Run evidence and decision

**FIN-02 and FIN-03 pass for the isolated candidate. Production remains on HOLD.** No critical or high-severity regression surfaced in the exercised scenarios. This conclusion does not cover a running deployment, sustained outages, every setting permutation, production credentials or trading effectiveness.

| Suite | Passed |
| --- | ---: |
| Application (including integration) | 135 |
| Analysis / API / backtest | 101 / 120 / 239 |
| Common / context / exchange-delta | 16 / 78 / 95 |
| Execution / indexes / journal | 216 / 18 / 56 |
| Market data / notification / reconciliation | 42 / 106 / 55 |
| Risk / signal / tracker / user | 191 / 455 / 22 / 38 |
| **Backend** | **1,983** |
| Frontend (130 files) | 672 |
| **Combined** | **2,655** |

All 17 Gradle test tasks executed. Counts are from fresh JUnit XML (zero failures, errors or skipped cases) and the Vitest summary. The backend build including formatting checks and packaging succeeded. Prettier, oxlint, TypeScript and Vite production build succeeded using the installed frontend dependencies. No clean-install or container-image build claim.

Four venue-dependent classes were excluded before discovery and are outside the totals: DeltaBracketSmokeTest, DeltaTestnetSmokeTest, DeltaWebSocketSmokeTest and DeltaChannelProbeTest. No production or testnet order was submitted. Use an isolated checkout without credentials, Java 21, Docker with the test images, cached Gradle dependencies and Node 22. Run from backend with the following temporary Gradle init file saved as `/tmp/tpm12.gradle` outside the repository.

```groovy
allprojects {
 tasks.withType(Test).configureEach {
   exclude '**/Delta*SmokeTest*', '**/DeltaChannelProbeTest*'
   outputs.upToDateWhen { false }
   environment = System.getenv().findAll { k,v -> !(k ==~ /^(DELTA_|ANTHROPIC_|OPENAI_|TRADEPILOT_|TELEGRAM_|SPRING_|KITE_|ZERODHA_).*/) }
 }
}
```

```sh
./gradlew --offline --max-workers=3 --continue -I /tmp/tpm12.gradle build
cd ../frontend
npm run format:check
npm run lint
npm test -- --maxWorkers=3
npm run build
```

Stop here for owner review. Remaining acceptance is FIN-04–08 (intelligence), FIN-09 (usability) and FIN-10 plus mature evidence (deployment decision). No automatic follow-on development.

## Milestone 3 — strategy, recovery and admission

Validated against 7e01a24e through #407 plus the test changes. Offline Gradle build with test tasks forced, provider credentials removed from test environments and Delta smoke/channel probes excluded. The first run on this revision failed during StrategyTrialIT teardown when a risk profile referenced the temporary account. Isolated that fixture with transactional rollback. Fresh XML across 17 modules (1,979 tests) and the rerun app suite (154) recorded zero failures, errors or skips. Final incremental build passed. Synthetic fixtures only for the comparisons below.

| Gate | Trace and boundary |
| --- | --- |
| FIN-04 · policy verified, rollback limited | AdoptionServiceTest covers candidate type rejection and actor/reason on replacement. StrategyHealthServiceTest separates insufficient evidence (default minimum 8 in 90 days), a pinned manual choice, a qualified replacement and suggestion only with adaptation off. StrategyTrialServiceTest covers the default three-day trial and loss extension. A trial ending permits normal checks, without certifying an edge. Recovery requires retiring the pick and re-adopting an eligible retained candidate through normal checks. No guaranteed restore, universal ranking or complete refusal history. |
| FIN-06 · keep inactive | ShadowRetestTest and RecoveryReplayTest exercise the closed-bar break proxy, confirmation, chase limit, missing bars and last eligible bar. Verify next-open entry, stop beyond the level by a quarter ATR, level-based target and remaining room after stressed costs. This cannot establish original thesis validity or current account risk. No execution authority. |
| FIN-07 · shared checks verified | BracketOrderPlacerTest pairs equivalent AI and adopted plans on BTC and XAUT, long and short, including fees, tax, stop slippage, quantity and outward testnet protection. PreTradeGateTest exercises limits, duplicate admission, stale data and reconciliation. OrderFlowCheckTest isolates opposing pressure by market. Balanced or absent flow can pass. These checks do not establish depth, spread, funding or realized fills. AdoptedStrategyRunnerTest covers playbook, enabled style, trial and venue-dependent AI agreement. Fixed-rule exemptions are outside this comparison. |

## Milestone 4 — FIN-09 owner walkthrough

**Engineering checks passed. Owner acceptance pending.** Base 4f352a54 plus the FIN-09 frontend changes. Format, lint, TypeScript and production bundle passed. Vitest passed 763 tests in 143 files. Before the fixes, four interrupted holds still called the mocked stop endpoint and two keyboard focus assertions failed. The new checks also cover hiding and reopening a pending stop.

Headless Chrome loaded the production bundle with intercepted synthetic requests. At 375 and 1440 pixels, 18 routes each covered Home, Accounts, Markets, instrument, Positions, trade, Autopilot, decision, Strategies, Reports, Replay, six settings pages and Panic. Missing responses exercised degraded screens. Charts rendered with synthetic candles, stale quotes were marked for verification and sign-out cleared the refresh token. At 320, 375, 768, 1024 and 1440 pixels, Home showed one disconnected-feed warning. The emergency dialog opened on Cancel, kept Tab from reaching the workspace and returned focus on Escape. No confirmation was submitted in Chrome. These checks do not certify exchange protection, every overlay, physical touch or screen-reader behavior.

### Naveen’s acceptance steps

Repeat on a phone and a desktop using an isolated fixture environment. Leave actual controls unchanged. Record device, browser, revision and pass or issue for each row. Use simulated failures only. Do not press Panic or confirm a stop on a connected account.

| Scope | What to verify on both devices |
| --- | --- |
| U01, U14 · workspace and identity | Identify broker and practice, testnet, real or unknown mode before acting. Switch broker and back. Sign out and sign in as a different fixture user. No prior positions, alerts or private notes should persist. Use keyboard navigation, Skip to workspace, More where present and Escape. |
| U02–04 · Home, charts and positions | Check separate BTC and gold units, missing balances, stale prices and a disconnected stream. Change candle size, inspect a candle and compare overlays with entry, filled size, protective stop quantity and targets. Distinguish partial fills, absent protection and unknown exchange state. |
| U05–07 · decisions and strategies | Follow a block to its data or risk reason, then a signal and a skip. Check model evidence, account outcome and practice result separately. Review a candidate and back out before adoption. |
| U08–09 · results and replay | Verify account and period, incomplete fees and small samples. Rewind before an event. Future evidence should disappear. Distinguish the actual exit from the simulated path. |
| U10–12, U15 · settings and delivery | Compare effective and pending limits, signal policy, sleep, exchange and security states. Inspect delivery failures and read-only alerts in the correct account. Do not save or send. |
| U13 · emergency | Open Stop everything, check initial Cancel focus, Tab and dismiss. In mocks only, interrupt a hold, verify no submission and check that an unreadable account stays unknown. A fresh post-action check is required for confirmed closure. |

Owner decision pending. Record exceptions before FIN-10. This walkthrough grants no live trading approval.
