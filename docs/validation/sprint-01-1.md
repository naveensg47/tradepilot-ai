# Sprint 01.1 post-merge integration and safety validation

**Recommendation — hold exchange-enabled rollout.** The combined build and database upgrade worked. Five isolated probes violated safety or privacy expectations. Two simultaneous gate checks also admitted more combined risk than the configured cap would permit once either exposure was visible. This report covers a local validation run, not an exchange account inspection or a profitability assessment.

## Baseline and evidence

Fetched master on 2026-12-16. Tested `9cee086d5c15ca171ae5954536c9e42b708fe34e`. Compared the Sprint 00 coordination baseline `51feba9` with master (111 changed files, 4,113 additions and 216 deletions). #107–110 changed ownership, emergency actions, identity and private review access. #111–112 added good-day protection, swing trailing, opening sessions and their UI. Reviewed ADRs 0068–0074, settings, migration inventory, build configuration, changed paths and relevant implementations. Dependency manifests and lockfile did not change. No production implementation, trading configuration or accepted ADR was changed by this validation.

| Check | Result |
| --- | --- |
| Environment | macOS, Java 21.0.2, Gradle 8.14.3, Spring Boot 4.1.3, Docker Engine 27.4.0, TimescaleDB 2.17.2 on PostgreSQL 16 |
| Frontend | Node 22.23.5, npm 10.9.9, React 19.3.1, TanStack Query 5.108.5, TypeScript 7.0.2, Vitest 5.1.2, Vite 8.4.1 |
| Clean master backend | `cd backend && ./gradlew --offline clean build --continue` passed. 837 tests including 42 app and 77 adapter tests. No skips, errors or failures. Standard build excludes testnet tasks. |
| Master frontend | `cd frontend && npm ci --offline && npm run check` passed. Prettier, oxlint, 220 Vitest tests, tsc -b and Vite production bundle. |
| Validation branch | Backend offline build passed with 857 tests (44 app, 813 module), zero skips, failures or errors. Frontend check passed with 222 tests plus formatting, lint, type checking and production bundling. Five negative diagnostic results are separate. |
| Image | Only backend/Dockerfile exists. No production image built. Less than 1 GiB free during validation and neither Temurin build nor runtime image cached. Docker-backed test databases worked. Recheck with sufficient disk using `docker build -t tradepilot:sprint-01-1 backend` without starting it. |

The clean baseline and expanded suite overlap. Do not sum them. Gradle reused unchanged tasks on later runs. All order activity used fakes. No real credentials, exchange smoke tests, testnet orders, live orders or migration of the owner's database were required.

## Findings requiring attention

1. **High — shared risk admission is not atomic.** In `PreTradeGateTest.concurrentSignalsSeeTheSameUnreservedSharedBudget`, BTC and gold checked together with a correlation of 0.8, a 3% per-trade setting and a 1.5 multiple. Both requests saw an empty ledger and were allowed 3% each. Total approvals reached 6% against 4.5%. This demonstrates a gate-level race. It does not establish that two orders filled. `PreTradeCheckRunner.check` checks before persistence and placement. Reserve capacity atomically per account, including pending entries, and recheck risk and kill state on retries. Verify duplicate events cannot double-reserve.
2. **High — previous owner context survives removal of the owner.** With a synthetic prior owner lesson, `DailyReviewService.review` included OWNER_CANARY in the next day's writer facts with ExchangeOwner.none(). It loads previous lessons before the owner check. `latestForReads` and `RecentCalls` also consume historical lessons. V27 feedback is keyed by analysis run, without user identity. Enforce provenance in reads, reviews, learned context and alert paths. Quarantine unverified history from prompt reuse while retaining spend accounting. Decide how to attribute legacy rows before enabling shared use. No actual third-party disclosure was tested.
3. **High — future decisions pass freshness validation.** A request with candle close 120 seconds ahead of the fixed clock passed `PreTradeGate`. It checks an upper age limit only. `CandleIngestor` filters unclosed bars, which reduces exposure on that path. Reject negative ages at the decision boundary and test clock skew and replay separately.
4. **High — identity can change while decoding.** A mocked 200 response cleared the session inside json() and still returned account A's data. `requestJson` checks generation before decoding. Recheck after awaited body and error decoding. The remounted React Query client test passed, so this is a stale return to the caller, not proof B saw A's cache.
5. **Medium — positive risk can round to zero.** A 0.0001% request at a 0.5 share passed with zero risk after four-place downward rounding. V23 requires positive stored risk. This is a synthetic boundary below normal defaults. A very small positive configured weaker share also deserves a floor check. Reject zero before persistence, without increasing configured risk.
6. **Medium — Telegram caption and retry handling.** A loopback server captured 1,025 characters in a photo caption. `TelegramChannel.sendPhoto` uses the entire first line when the message is long. It uploads the photo before sending the follow-up text. A failure between them can duplicate a photo on whole-message retry. Bound the first line and track delivery by part. Long caption reproduced, retry duplication inferred from source.
7. **Medium — presentation and reporting.** `SetupQuality.UNGRADED` uses A_PLUS when grading is disabled. The UI says full or half size even for custom shares or when other caps reduce size. Show grading status, actual effective risk and its reasons. `ReportsFlowIT` confirms numeric plannedEntry and pnl with the app mapper, whereas ReplayTrade declares strings. Align the schema and fixtures. Day replay filters trades and target hits by user, but its plan query includes trade-derived re-entries by symbol and date. Map replay now excludes re-entries. Verify account filtering before presenting derived ideas to other users.
8. **Medium — detection is displayed as an AI request.** The opening card reconstructs patterns from candles and says the AI was asked. The budget test shows a qualifying pattern can be blocked. Record and display detected, AI requested, decision approved and order executed as separate events. WAITING can represent next week while the label says later today. Show date and zone.

### Reproduce the five failing expectations

The [diagnostic patch](sprint-01-1-probes.patch) contains the five assertions that failed in separate experiments. They are not part of the green default suite. In a clean disposable checkout of this branch with dependencies available, apply it from the repository root. These are expected failures until addressed. The Telegram test uses localhost.

```sh
git apply --check docs/validation/sprint-01-1-probes.patch
git apply docs/validation/sprint-01-1-probes.patch
(cd backend && ./gradlew --offline --continue :modules:risk:test --tests '*PreTradeGateTest' :modules:signal:test --tests '*DailyReviewServiceTest' :modules:notification:test --tests '*TelegramChannelTest')
(cd frontend && npm test -- src/api/http.test.ts)
git apply -R docs/validation/sprint-01-1-probes.patch
```

## Migration and data preservation

Master ships V1–V36 and V41. V37–V40 are burned reservations. There is no V40 column or historical quarantine. The original #110 draft description is obsolete. ADR-0071 deliberately keeps earlier reviews and owner inputs. The stronger isolation requirement in this validation brief therefore remains unmet. The work log also still listed merged #111–112 as open and has been corrected on this branch.

The clean integration run started disposable TimescaleDB instances. SprintMigrationIT targeted V36, seeded synthetic rows, then applied exactly one migration and ran Flyway validation at V41. It compared every original column via JSON in app_user, discipline_profile, pending_setting_change, exchange_api_key, discipline_event, daily_review, trade, pre_trade_check and analysis_run. The fixture included an open trade, nondefault risk, a pending change, synthetic ciphertext and AI usage. V41 added 2% and half-size defaults and extended the event constraint. Existing review accounting tests also passed. The fixture checks preservation, not decryptability of a real key or restoration of a production backup.

## Seven integrated scenarios

| Scenario | Observed result and boundary |
| --- | --- |
| 1. Opening → risk → entry → TP1 → swing → exit | TradeManagerTest.openingReadThroughRiskToPartialSwingAndManualExit passed. A real opening detector supplied the direction, price and timestamp. A deterministic stand-in accepted the setup with fixture levels, the real pre-trade gate used mocked account state, and the in-memory book simulated a four-contract fill. TP1 left two contracts, the stop tightened to 97,260 and a manual close request followed. No model, live fill or final settlement was simulated beyond these boundaries. |
| 2. Win before prepared entry | PreTradeGateTest rechecked the same request after a banked 200 on 10,000. Standard grade took 3% to 1.5% before the win and 0.75% after it. This exercises a fresh check, not every path between check and submit. |
| 3. Sleep plus protective sizing | The same request dropped to 0.375% after sleep. The configured 3% stayed intact. A linked open trade exhausted the reduced shared cap and a later loss locked the day. |
| 4. Panic during pending swing edit | A latch held the fake exchange edit while panic cancelled protection and verified the simulated close. A late rejected edit left the recorded stop unchanged. Separate timeout coverage found no local tightening or cancellation. The test does not guarantee the remote result of an ambiguous response. |
| 5. Paper with open exposure | A mocked account had no active exchange mode but retained the configured owner. Missing protection paused entries, restoring the stop cleared the mismatch. TradingAccountServiceTest independently checks ownership does not transfer. |
| 6. Restart during protection | A 1.25% custom threshold stayed inactive at 124.99 and activated at 125.00. After a loss, rebuilding DisciplineEngine over the same repository retained half size. This is service reconstruction, not a process restart against a production database. |
| 7. Concurrent signals | The barrier test reproduced the shared-cap admission issue above. Its passing assertions **document the observed unsafe outcome**. Replace them with a total-risk invariant when the reservation fix lands. |

## Feature coverage and limits

**Ownership and emergency actions.** ExchangeOwnerCheckTest, TradingAccountServiceTest, BracketOrderPlacerTest, TradeReconcilerTest, ExchangeKeyFlowIT and TradeFlowIT cover absent, invalid and conflicting IDs, startup with existing exposure, non-owner refusal, paper transitions, unreadable keys and untracked orders. KillSwitchTest covers personal pauses, queued entry vetoes, acknowledgements, residual positions, delayed fills, missing keys, unavailable final snapshots, a bounded second close and reset. ADR-0069 permits a second reduce-only close. Verification describes observed snapshots only. The entry lock is process-local. JdbcExchangeKeyRepository.requireMutable checks mode and local live rows. It cannot establish that an untracked venue position or a concurrent credential change is safe. Non-owner and owner paths were not exhaustively interleaved across instances.

**Session and AI isolation.** ADR-0070 retains localStorage with a sign-in identifier and Web Locks. Session tests cover refusal, network outage, logout during refresh, tab changes, retry and stale 401 handling. SessionApp.test.tsx mounted the real provider, switched A to B and checked both cached and late A writes. A separate decode probe failed. Owner-only endpoint tests passed. The historical canary reached review facts without an owner. A recipient seeing generated private content or a cross-chat alert was not demonstrated. Do not infer full prompt isolation from HTTP 403 tests.

**Good day.** GoodDayTest and DisciplineSettingsServiceTest cover default and custom thresholds, disabled protection, stop and half modes, subsequent losses, daily reset, the 0.1% overlay floor, immediate tightening and deferred loosening. DisciplineEngine consumes realized P&L, not unrealized mark movements. AutopilotTradeLedger adds paper and exchange realized P&L and counts both sets of entries. Equity depends on current mode and wallet availability. Switching modes can therefore change the target basis. A win and loss between evaluations, simultaneous settings changes, pre-authorized retries and every re-entry route remain unproven.

**Swing trail.** The execution tests cover both sides, pre-TP1 suppression, two right neighbours, directional tick rounding, ATR fallback, minimum distance, TP2 locking, monotonicity, repeated and reordered bars, partial exits and adopted-strategy behavior. The buffer replaces duplicate timestamps and sorts. StopRules counts neighbours without checking five-minute continuity. Missing bars or late replacements deserve an explicit freshness rule. Restart empties the buffer. At strength two, five closes are needed for a pivot. Paper accounting derives outcomes from the signal tracker and allowed risk. The backtest uses its own ATR trail at signal closes and lacks the live good-day overlay. Do not infer a profitability improvement from these tests.

**Opening bell.** The new matrix covers both directions and instruments across London and New York winter, summer and differing DST weeks in March and October. Tests exercise exact breakout distance, weak bodies, fake-outs, weekend exclusion, custom schedules, incomplete ranges, repeat lookups, AI cadence override and budget exhaustion. Defaults use 08:00 London and 09:30 New York local time. The frontend formats browser-local time. A specified-session test confirmed that off-day status can show the next scheduled open. The detector is stateless and repeatable after reconstruction. It does not place an order. Setup enums and prompt labels exist. The card cannot prove a request, acceptance, approval or execution. End-to-end deduplication across restarts, missing or out-of-order range timestamps, opening-specific news vetoes, setup persistence through reporting and browser timezone switching remain unverified.

## Sprint 00 disposition

| Finding | Disposition |
| --- | --- |
| Future timestamps | Still present at the decision gate. Historical candle filtering only partially mitigates it. |
| Telegram captions and partial delivery | First-line limit failure reproduced. Partial-delivery replay risk remains by inspection. |
| Setup grading and badge | Still present when grading is disabled, shares differ from 0.5 or effective caps apply. |
| Rounding to zero | Still reproducible at the gate. The overlay floor alone does not cover later scaling. |
| Re-entry and replay visibility | Partially addressed. Map replay excludes derived re-entries and trades are scoped. Day plan visibility remains shared. |
| Replay numeric schema | Still present. Server numbers disagree with the TypeScript trade fields. |

## Next decisions

Keep exchange execution off pending fixes and independent review. Prioritize account-scoped provenance, atomic risk reservation, age and positive-risk validation, and late response rejection. Rerun the diagnostic assertions after fixes and promote them into the default suite. Confirm the policy for owner changes, shared re-entry ideas and cross-mode P&L. Complete the Docker image build and remaining concurrency and browser scenarios before declaring release readiness. Naveen retains approval and merge authority.
