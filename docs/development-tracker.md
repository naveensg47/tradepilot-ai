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
| IR-01 | BLOCKER | Atomic admission (shared cap, one open trade per market) | IN PROGRESS | V-thread, `claude/project-thread-7ganjo`, ADR-0075, V42 | none | V-thread to record | Reservation of *pending/ambiguous* intents (R05) may need a second step after the lock lands | Concurrent BTC/gold cannot exceed the shared cap; same-market double entry refused by DB |
| IR-03 | HIGH | Reject future-dated and expired decisions | IN PROGRESS | V-thread (same PR as IR-01) | none | V-thread to record | | Future and stale boundary tests pass |
| IR-05 | MEDIUM | Positive effective risk after rounding | NOT STARTED | R-thread, after IR-01 | IR-01 (same files) | | Waits for IR-01 to merge (PreTradeGate) | Zero-after-rounding vetoed; never rounded up |
| IR-12 | HIGH | Credential transitions keep owner/credential identity | NOT STARTED | R-thread | none | | | Key rotation refused with open exposure; fail-closed decrypt kept |
| IR-14 | HIGH | Final admission fence before send/retry | NOT STARTED | R-thread, after IR-01 | IR-01 | | Builds on IR-01's lock | Good-day/sleep/kill changes between prepare and send veto the send |
| IR-13 | HIGH | Emergency lifecycle never labels unknown as flat | NOT STARTED | R-thread | none | | Must keep ADR-0069 bounded retry | Late fill / cancel ambiguity / unreadable snapshot stay "unknown" |
| IR-02 | HIGH | AI provenance for review lessons | NOT STARTED | R-thread | R03 | | ADR-0071 keeps owner lessons in shared reads; only provenance checks are in scope | Owner replacement does not reuse the old owner's lessons |
| IR-04 | HIGH | Session response fencing after body decode | IN PROGRESS | V-thread (frontend PR) | none | V-thread to record | | A-to-B during decode never shows A's data |
| IR-10 | HIGH | Re-entry plans go to the originating account only | NOT STARTED | R-thread, after IR-01 | IR-01 (PreTradeCheckRunner fan-out) | | Today `SignalCreatedEvent` fans out to every account; a re-entry needs a target account | Two-account fixture: re-entry checked only for the stopped trade's owner |
| IR-17 | MEDIUM | Mode-aware discipline (paper vs exchange P&L) | BLOCKED | R-thread | Naveen | | **Product decision**: should daily loss / good day combine paper and exchange results? | Owner decision recorded, then separate or combined ledgers tested |
| IR-18 | MEDIUM | Durable, idempotent good-day activation | NOT STARTED | R-thread | none | | Keep 2% default, threshold and stop/half choice (ADR-0072) | Win-then-loss, restart and midnight tests pass |
| IR-15 | MEDIUM | Swing trail needs contiguous 5m bars | IN PROGRESS | V-thread (same PR as IR-01) | none | V-thread to record | | Gap falls back to ATR trail; never loosens |
| IR-19 | MEDIUM | Opening-bell lifecycle and dedupe | NOT STARTED | R-thread | IR-11 | | | Stable setup identity; DST and missing-bar tests |
| IR-06/07 | MEDIUM | Telegram caption bound + per-part delivery receipts | PR OPEN | R-thread, `backend/telegram-delivery-receipts` | none | notification module 76/76 (new CaptionsTest, 5 AlertServiceTest cases, TelegramChannelTest) | Receipts in memory (no migration while V42 is in flight); after a restart a half-delivered alert may repeat once. Exactly-once is not promised | Photo-ok/text-fail does not resend the photo; restart keeps receipts |
| IR-08 | MEDIUM | Truthful setup grade | PR OPEN | R-thread, `backend/truthful-setup-grade`, `frontend/truthful-setup-grade` | none | Backend: risk, execution, api module tests; frontend: 224/224 vitest, tsc, oxlint, prettier | Grading-off stored as NULL (no migration; ADR-0064 amendment 1) | Grading off never shows A+; badge shows the actual risk |
| IR-09 | LOW | Day-replay decimal contract | NOT STARTED | R-thread | none | | Sprint 00 B00-18 | Schema, types and fixtures agree |
| IR-11 | MEDIUM | Truthful opening-bell status | IN PROGRESS | V-thread (frontend card wording) | none | V-thread to record | Persisting each stage separately (detection, AI request, decision, veto, submit, fill) is a follow-up | Exhausted budget never shows "AI asked" |
| IR-20 | LOW | Evidence consistency (work log vs migrations) | IN PROGRESS | V-thread updates the #113 rows | none | | V37-V40 burned | Work log matches `db/migration` |
| IR-16 | MEDIUM | Policy parity research/paper/exchange (Sprint 03) | NOT STARTED | R-thread | R12 | | Keep ADR-0067 | Same data and costs compared |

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
| R04 | Settings lifecycle (configured/effective/pending) | NOT STARTED | R00 | |
| R05 | Execution capacity and protection | IN PROGRESS (IR-01) | R01 R04 | Durable intents + partial-fill protection after IR-01 |
| R06 | Fill accounting | NOT STARTED | R05 | |
| R07 | Durable observations and triggers | NOT STARTED | R00 | |
| R08 | Replay ordering and close coverage | NOT STARTED | R07 | |
| R09 | Paper precision and scorecard | NOT STARTED | R08 R06 | |
| R10 | Mode-aware reporting | NOT STARTED | R06 R08 R09 | Shares the IR-17 decision |
| R11 | Missed-opportunity attribution | NOT STARTED | R10 | ADR-0063 funnel exists; extend |
| R12 | Research integrity | NOT STARTED | R04 R08 R09 | Keep ADR-0067 |
| R13 | Notifications and settings surfaces | NOT STARTED | R01 R02 | With IR-06/07 |
| R14 | Authorized strategy experiments | NOT STARTED | R01 R12 R10 | |
| R15 | Multi-timeframe market radar (1m/3m/5m) | NOT STARTED | R08 R11 | |
| R16 | Bounded AI and experiments | NOT STARTED | R15 R14 R11 R03 | |
| R17 | Replay and learning extensions | NOT STARTED | R16 R03 R10 | Reuse ADR-0066 |
| R18 | Terminal integration (U01-U15) | NOT STARTED | R11 R13 R17 R02 | |
| R19 | Commercial expansion | DEFERRED | R18 | Separate readiness review |

## Next executable action

1. R-thread: IR-08 and IR-06/07 PRs open; next IR-18 durable good day,
   IR-13 emergency lifecycle, IR-12 credential transitions (none touch the IR-01 files).
2. After the IR-01 PR merges: IR-05, IR-14, IR-10 on top of the new entry lock.
3. IR-17 waits for Naveen's answer on combining paper and exchange results.
