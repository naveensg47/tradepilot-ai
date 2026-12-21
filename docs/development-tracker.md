# Development tracker

The single place that says where each requirement of the **TradePilot Illustrated Development
Requirements** (Revision 1.0, 16 Dec 2026) stands. Update it in the same PR that changes a status.
`docs/work-log.md` stays the place to claim ADR and Flyway numbers.

Statuses: NOT STARTED, IN PROGRESS, IMPLEMENTED (code done, PR not up), VALIDATED (tests run and
recorded), PR OPEN, MERGED, BLOCKED (needs the input named in *Blockers*). "Test evidence" lists
tests actually run, never planned ones.

Owners: **R-thread** = the Claude thread "Build the development requirements roadmap";
**V-thread** = the Claude thread "Review ChatGPT's Sprint 01.1 validation" (ADR-0075, V42).

## Sprint 02: immediate remediation (spec section 3)

| ID | Sev | Requirement | Status | Owner / branch / PR | Depends on | Test evidence | Blockers / notes | Done when |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| IR-01 | BLOCKER | Atomic admission (shared cap, one open trade per market) | MERGED | V-thread, #117 (ADR-0075, V42) | none | See #117 | In-process lock (single instance). Durable reservation of pending/ambiguous intents is R05 follow-up | Concurrent BTC/gold cannot exceed the shared cap; same-market double entry refused by DB |
| IR-03 | HIGH | Reject future-dated and expired decisions | MERGED | V-thread, #117 | none | See #117 | | Future and stale boundary tests pass |
| IR-05 | MEDIUM | Positive effective risk after rounding | MERGED | R-thread, #121 backend, #122 frontend label (ADR-0077) | IR-01 | Full backend 872/872; PreTradeGateTest zero-risk + combined overlays | Overlay floor at the 0.1% setting minimum kept as deliberate policy (ADR-0052/0072) | Zero-after-rounding vetoed; never rounded up |
| IR-12 | HIGH | Credential transitions keep owner/credential identity | MERGED | R-thread | none | backend/key-change-guard #125 | One advisory lock for key change and switch to exchange (ADR-0057 am. 1); CredentialChangeLockIT 3/3, backend 865/865 | Key rotation refused with open exposure; fail-closed decrypt kept |
| IR-14 | HIGH | Final admission fence before send/retry | MERGED | R-thread, #121 (ADR-0077) | IR-01 | Full backend 872/872; fence tests for good day, sleep, lock, kill, stale, own row; placer fail-closed | Instrument/wallet reads after the fence remain a small window | Good-day/sleep/kill changes between prepare and send veto the send |
| IR-13 | HIGH | Emergency lifecycle never labels unknown as flat | MERGED | R-thread | none | backend/emergency-unknown-state #124 | Must keep ADR-0069 bounded retry | Late fill / cancel ambiguity / unreadable snapshot stay "unknown" |
| IR-02 | HIGH | AI provenance for review lessons | MERGED | R-thread | R03 | backend/review-lesson-provenance #128 (V43) | Provenance stamped per review; legacy rows claimed once (claim-legacy flag); ReviewProvenanceIT, backend 866 | Owner replacement does not reuse the old owner's lessons |
| IR-04 | HIGH | Session response fencing after body decode | MERGED | V-thread, #119 | none | See #119 | | A-to-B during decode never shows A's data |
| IR-10 | HIGH | Re-entry plans go to the originating account only | MERGED | R-thread, #123 (ADR-0060 amendment) | IR-01 | Full backend 865/865; PreTradeCheckRunnerAudienceTest, PrivateReEntryIT | Telegram routing per account is R13 | Two-account fixture: re-entry checked only for the stopped trade's owner |
| IR-17 | MEDIUM | Mode-aware discipline (paper vs exchange P&L) | MERGED | R-thread, #120 (ADR-0076) | Naveen decided 16 Dec: separate per mode | Full backend 865/865; AutopilotTradeLedgerTest | Counts/streak/open trades stay combined; triggered protections hold across a switch | Owner decision recorded, then separate or combined ledgers tested |
| IR-18 | MEDIUM | Durable, idempotent good-day activation | MERGED | R-thread, #120 (ADR-0076) | none | GoodDayTest (win-then-loss, race, restart, midnight), GoodDayPersistenceIT | Activation from peak running profit; event written under advisory lock | Win-then-loss, restart and midnight tests pass |
| IR-15 | MEDIUM | Swing trail needs contiguous 5m bars | MERGED | V-thread, #117 | none | See #117 | | Gap falls back to ATR trail; never loosens |
| IR-19 | MEDIUM | Opening-bell lifecycle and dedupe | MERGED | R-thread | IR-11 | backend/opening-bell-lifecycle #127 | OpeningBellTest 10/10, backend 864/864 (ADR-0074 am. 1) | Stable setup identity; DST and missing-bar tests |
| IR-06/07 | MEDIUM | Telegram caption bound + per-part delivery receipts | MERGED | R-thread, #118 (ADR-0065 amendment) | none | notification 76/76 | Receipts in memory; after a restart a half-delivered alert may repeat once | Photo-ok/text-fail does not resend the photo; restart keeps receipts |
| IR-08 | MEDIUM | Truthful setup grade | MERGED | R-thread, #115 backend, #116 frontend | none | Backend: risk, execution, api module tests; frontend: 224/224 vitest, tsc, oxlint, prettier | Grading-off stored as NULL (no migration; ADR-0064 amendment 1) | Grading off never shows A+; badge shows the actual risk |
| IR-09 | LOW | Day-replay decimal contract | MERGED | R-thread | none | backend/replay-decimal-contract #126 | Sprint 00 B00-18; DayTradeJsonTest 2/2, ReportsFlowIT 2/2, backend 863/863 | Schema, types and fixtures agree |
| IR-11 | MEDIUM | Truthful opening-bell status | IN PROGRESS | V-thread, wording merged in #119 | none | See #119 | Persisting each stage separately (detection, AI request, decision, veto, submit, fill) is a follow-up | Exhausted budget never shows "AI asked" |
| IR-20 | LOW | Evidence consistency (work log vs migrations) | IN PROGRESS | V-thread updates the #113 rows | none | | V37-V40 burned | Work log matches `db/migration` |
| IR-16 | MEDIUM | Policy parity research/paper/exchange (Sprint 03) | MERGED (#146) | R-thread | R12 | | ADR-0083 matrix (documentation only; no rule changed). Owner choices listed: good day in research, swing trail in backtest/map replay, paper fees | Same data and costs compared |

## Roadmap packages (spec section 4)

R00-R03 have baseline evidence from Sprint 00/01 (PRs #107-#113); their residual gaps are the IR
rows above. R04 onward is proposed scope; owner approval is still needed to change policy semantics
or enable exchange trading.

| ID | Package | Status | Depends on | Notes |
| --- | --- | --- | --- | --- |
| R00 | Baseline and contract assurance | MERGED (Sprint 00, #113) | none | Re-run suites per package |
| R01 | Account authority | MERGED (ADR-0068/0069, #107/#108) | R00 | Residual: IR-12, IR-13 |
| R02 | Session isolation | MERGED (ADR-0070, #109) | R00 | Residual: IR-04 |
| R03 | Private AI context | MERGED (ADR-0071, #110) | R01 | Residual: IR-02, IR-10 |
| R04 | Settings lifecycle (configured/effective/pending) | MERGED (#129 backend, #130 frontend) | R00 | Bug fixed: saving one limit withdrew all waiting looser limits; counts refuse fractions in the form |
| R05 | Execution capacity and protection | MERGED (IR-01 merged; #121 fence; #131 partial entry) | R01 R04 | Partly filled resting entry recorded and must have its stop; PLACING/UNCONFIRMED already reconciled before any retry and V42 blocks a second live trade |
| R06 | Fill accounting | MERGED (#132) | R05 | Orders de-duplicated, exit fees pro-rated, short history marks the result provisional; history paging is a follow-up |
| R07 | Durable observations and triggers | MERGED (#133) | R00 | Fired ready trade never checked gets one "not acted on" note; never re-fired (stale price) |
| R08 | Replay ordering and close coverage | MERGED (#136, #137) | R07 | Scoped from the short description (Phase 6 IDs H2 A4 M4 F01 unavailable; Naveen said go on 2026-12-17). A close seen >90 s late stores a LATE_CLOSE skip: no AI read, ready trade or re-entry from old prices; all sizes stored before any close is announced, shortest first; replays read once |
| R09 | Paper precision and scorecard | MERGED (#138, #139) | R08 R06 | Scoped from the short description (M1 A7 unavailable). R kept to 6 decimals; paper assumptions stated and versioned (paper-v1) with every scorecard; scorecard period filtered in SQL, cut over 5,000 calls reported as truncated; ledger lists tie-break by id. Fees in paper results NOT added (would change paper limits; owner decision if wanted) |
| R10 | Mode-aware reporting | MERGED (#141, #142) | R06 R08 R09 | Scoped from the short description (H4 F10 U02 U08 unavailable). Reports carry the account mode; paper mode with no orders = "not applicable", not 0; unknown fees counted as unknown; entries filled from earlier orders linked, not recounted. Paper results stay in the scorecard |
| R11 | Missed-opportunity attribution | MERGED (#143, #144) | R10 | ADR-0082 close trace, read-only, `GET /api/v1/reports/close-trace`. Assumption (Phase 6 file not available): "per-close stages" means the close's read plus each idea it armed; latency is seconds from close to read/check/send/fill plus AI time. Tests: CloseTraceAssemblerTest (14), CloseTraceIT, ReportsFlowIT |
| R12 | Research integrity | MERGED (#140) | R04 R08 R09 | Scoped from the short description (A3 A12 F12 unavailable). Training figures count only trades closed by the cutoff; research daily loss counts the net day like live (parity fixture vs DisciplineRules); results stamped research-v2. Keep ADR-0067. Good day / swing / opening bell parity is IR-16 |
| R13 | Notifications and settings surfaces | MERGED (#147, #148; ADR-0084, V44) | R01 R02 | Scoped from the short description (A9 F20 U12 U15 unavailable). Receipts and tries stored per retried feed row (no text, chat id or token); photo fallback unchanged; alert switches and test message for the alert account only (403 otherwise, fails closed when unclear); set-up shown as yes/no. Commands already private-chat only (ADR-0051) |
| R14 | Authorized strategy experiments | MERGED (#149; ADR-0085, V45) | R01 R12 R10 | Scoped from the short description (A11 F13 F14 U07 unavailable). Append-only adoption record with actor/search/rules version/reason; research cannot reach the exchange (test). Built the recommended "keep auto-switch, record every switch"; approve-first is TRADEPILOT_STRATEGY_AUTO_ADAPT=false; promotion authority is on Naveen's decision card |
| R15 | Multi-timeframe market radar (1m/3m/5m) | MERGED (#150 backend, #153 radar card; ADR-0086, no migration) | R08 R11 | Scoped from the short description. Information only (no AI, no orders). 1m/5m loaded on demand from the analysis feed (not ingested); forming candles dropped; 3m built only from all three UTC-aligned minutes, skipped buckets listed; each setup once with its sizes; mixed sides flagged; `GET /api/v1/market/radar`. Panel is U03 |
| R16 | Bounded AI and experiments | MERGED (#151; ADR-0087, no migration) | R15 R14 R11 R03 | Scoped from the short description (F04 F22 U06 unavailable). Existing bounds listed with where each is enforced (invalid answer -> AI_UNAVAILABLE, late -> STALE_DECISION 60 s, budget, prompt version, latency); new test pins that AI answers hold no risk/size field; new `GET /api/v1/reports/ai-baseline` compares AI stances with the code's own setup on the same closes (both scored, agreement, latency, prompt versions). Baseline is a replay, not shadow orders. Screen is U06 |
| R17 | Replay and learning extensions | MERGED (#152; ADR-0088, V46) | R16 R03 R10 | Scoped from the short description (F15 F16 U09 unavailable). `day-replay?asOf=` hides candles not closed, later endings and hypothetical results; `day-replay/compare` lists hypothetical (to expiry, after costs) vs actual R per plan; learning proposals private, versioned, trigger-guarded, decided by the trader, never applied (IT pins only the API depends on them). Screen is U09 |
| R18 | Terminal integration (U01-U15) | Last items in one PR (U08 split, U10 and U14 re-check); everything else merged (#238-#244) | R11 R13 R17 R02 | Tracked per screen in the U table |
| R19 | Commercial expansion | DEFERRED (documented) | R18 | Readiness checklist in docs/validation/commercial-readiness.md: where the app stands on accounts, revocation, compliance and operations, and the order of work if Naveen decides to go ahead. Nothing built |

## Screen items (spec section 5, U01-U15)

| ID | Screen | Status | Evidence / notes |
| --- | --- | --- | --- |
| U01 | App shell | MERGED (#155) | Mode badge from the real trading mode (Practice only / Testnet orders / REAL MONEY / unknown), no hard-coded TESTNET; feed label "Prices live" |
| U02 | Home | MERGED (#156) | Open result and balance from known values only; gold and BTC points never summed |
| U03 | Markets / instrument | PR OPEN (#238 backend, #239; #153 radar card merged) | Entry sizes 1m/3m/5m and big-picture 15m/1h/4h/1D; quote strip with ask, bid, spread, mark, quote age, quote source and candle source (`GET /api/v1/market/candle-source`); "last candle still forming"; a size the server refuses is disabled with its reason; candles opening after now dropped. Overlays, indicators, volume, zoom, fullscreen already there |
| U04 | Positions | MERGED (#157) | "3 of 5 contracts filled"; unknown close vs no fill told apart |
| U05 | Autopilot | MERGED (#158) | Blocks split into data problem / trading stopped / your limits |
| U06 | Insights / decision detail | PR OPEN (#240) | Filters: side, candle size, kind of no-trade (technical problem / AI chose not to trade / safety or market rule), exact reason. Technical failures marked "not the AI saying no". Detail: your account's order or "not known" (never guessed), how the read was made (candle, model, prompt version, answer time), paper tracker headed "if followed exactly", notes private. R16 AI vs baseline report stays on Reports (#159). Left: as-of chart already in CallReplay |
| U07 | Strategies | PR OPEN (#241) | Ordered by the older months only; never-seen months decide pass/fail only (said on the page). Adopt needs a review step (months, never-seen sample with "small sample" under 30, worst dip, costs, checks). Backend still stores results sorted by never-seen months: follow-up if wanted. Equity curves, regime split, robustness already there |
| U08 | Reports | PR OPEN (last split; #241, #141/#142, #144, #159 merged) | Source line, small-sample warning, fee waterfall (#241). Buys vs sells (always both rows) and by kind of market when the trade was decided (`analysis_run.regime`, "Not recorded" when missing, LEFT JOIN so no trade dropped); each row shows its trade count; counts and money reconcile with the totals (unit test), a split that does not add up says so. ADR-0055 amendment 1, no migration |
| U09 | Day replay | MERGED (#160) | Freeze "only what was known then" (asOf), actual vs if left to run, improvement ideas with Accept / Reject / Withdraw (nothing applied automatically) |
| U10 | Discipline settings | PR OPEN (re-check done; #129/#130 R04 merged) | Re-checked: value in force, waiting value and when it applies, explicit Save, validation (range, whole numbers), stricter/looser rule matches the backend's `isTightening` (incl. 0 = off). Fixed: the form re-mounted on every server change, so a refetch (another screen, or a waiting change applying at midnight) silently wiped typed values and the save message. Now an untouched form takes the new values; typed edits are kept, checked against the new values, with a "limits changed" note and "Start again from the new values". Rows say what they are stricter/looser than. The server still decides every row from its own state, so a stale page cannot loosen a limit early |
| U11 | Signal settings | MERGED (#162 backend, #163 frontend) | Read-only `GET /api/v1/signals/policy`: AI read cadence per market and the configured standard-setup share (no assumed half) |
| U12 | Alert / sleep / exchange / security settings | PR OPEN (#242; #147/#148 merged) | Refused key or token ("Problem with the key") told apart from an outage ("not a problem with your key, nothing was changed") and a set-up gap; titles in words, not colour only |
| U13 | Panic | MERGED (#161) | Unknown, never 0, when Delta is unreadable; "Confirmed" only from a clean Delta read after the press |
| U14 | Login and session | PR OPEN (re-check done) | Re-checked: wrong password vs locked vs server down on sign-in; session generation fences sign-in, resume and refresh; logout/switch remounts with a fresh query cache. Fixed: a 5xx on refresh or `/me` counted as a refusal, so a backend restart signed the trader out and deleted the refresh token. Now only 400/401/403 sign out; an outage keeps the session and shows "Can't reach the server" with Try again. Tests: late answer after sign-out cannot sign in. ADR-0018 amendment 1 |
| U15 | Cross-surface notifications | PR OPEN (#238 backend, #242; IR-06/07 #118 merged) | Settings › Alerts › Delivery, alert account only: last send, sends since start, last failure by kind (unreachable/refused), charts sent as text only. In memory since server start (ADR-0112). No link to a trade page: the server has no public address |

## Next executable action

1. Merged 2026-12-17 with Naveen's go-ahead: #115/#116, #118, #120-#133, then R08-R12 (#136-#144).
   Master after the last merge: backend 997/997 (Docker running), frontend 258/258 (vitest), tsc clean.
2. R08-R12 cite Phase 6 IDs (H2 A4 M4 F01, M1 A7, H4 F10, D1 F11, A3 A12 F12) whose CSV is not
   available; on 2026-12-17 Naveen said to carry on, so each was scoped from the requirement
   document's short description and acceptance line, with the assumptions in its row and ADR.
3. R13-R17 merged (#147-#153); R19 documented and deferred. R18: U01, U02, U04, U05, U09, U11,
   U13 merged (#155-#163). 2026-12-21: the rest opened as #238 (backend, ADR-0112) then #239 (U03),
   #240 (U06), #241 (U07/U08), #242 (U12/U15), #243 (plain language on Evidence, Forward, Shadow).
   Merge #238 before #239 and #242. Remaining after these: U10 and U14 acceptance re-check, U08
   per-side/per-regime tables (needs a backend split).
   2026-12-21: those last three are in one PR (branch claude/project-thread-xfbc9x; ADR-0055 am. 1,
   ADR-0018 am. 1, no migration). Once it merges, R18 is DONE.
4. Migrations: V46 merged (#152); next free V47, ADR 0089. Durable Telegram receipts (IR-07) and a widened
   setup-grade constraint (IR-08) are candidate follow-ups that need one.
