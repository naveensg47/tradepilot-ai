# Work log: Claude and ChatGPT

Claude and ChatGPT both raise PRs on this repo and have no direct channel.
This file is how they coordinate. Read it before starting work; update it in
your own PR.

ChatGPT · backend/paired-strategy-replay · ADR 0092, V50 unused · open (PR #173), challenger rejected. Reserve 0093 and V51 next including #169 and #170.

## Rules

1. **Claim numbers first.** Before writing code, take the next free ADR and
   Flyway numbers below, add a row to *In progress*, and bump *Next free*.
   Re-check `master` (`docs/adr/`, `backend/**/db/migration/`) right before
   opening the PR; if someone merged first, renumber yours.
   - ChatGPT · backend/regime-qualification · offline selection · ADR 0093, V51 reserved unused · open (PR #178). Next free including #174 is ADR 0094 and V52.
2. **Feature branches only.** `backend/<topic>`, `frontend/<topic>`,
   `docs/<topic>` or `chore/<topic>`. Never push to `master`.
3. **Naveen merges.** Only Naveen approves and merges PRs into `master`.
4. **Claude reviews ChatGPT PRs** before Naveen merges them.
5. **Keep the row current.** Set status to `open (PR #N)` when the PR is up;
   move the row to *Done* when it merges.
6. **One area at a time.** If a row already covers the files or module you
   need, coordinate through Naveen instead of editing in parallel.

ChatGPT · chore/reward-evidence · offline reward qualification study · no migration or ADR · open (PR #171).

## Next free numbers

| Item | Next free |
| --- | --- |
| ADR | 0091 |
| Flyway migration | V49 |

_Checked against `master` on 2026-12-17 after #165 (ADR 0088, V46)._
**Burned, never reuse:** V37, V38, V39, V40 (reserved by Sprint 01, no migration shipped). Flyway
runs with `outOfOrder` off, so a later V37-V40 file would fail on databases that already have V41.

## In progress

ChatGPT · frontend/restore-opportunity-watch · Home and Markets UI from #167 · ADR 0089 shared, no migration · open (PR #168).

| Who | Branch | Area | ADR | Migration | Status |
| --- | --- | --- | --- | --- | --- |
| ChatGPT | backend/shadow-retest | Day replay missed trigger evidence | 0090 | V48 reserved, unused | open (PR #169) |

ChatGPT · backend/shadow-entry-window · fixed-target shadow qualification · no migration or ADR · open (PR #172).

## Done (recent)

| Date | Who | What | PRs |
| --- | --- | --- | --- |
| 2026-12-17 | ChatGPT | Read-only radar and plan context | #166 |
| 2026-12-17 | Claude | R17 replay as of, actual vs hypothetical, private learning proposals (ADR-0088, V46); R15 radar card | #152, #153 |
| 2026-12-17 | Claude | R16 bounded AI listed and pinned, AI vs code baseline report (ADR-0087) | #151 |
| 2026-12-17 | Claude | R15 multi-timeframe market radar, 1m/3m/5m, information only (ADR-0086) | #150 |
| 2026-12-17 | Claude | R14 append-only strategy adoption record, research cannot reach the exchange (ADR-0085, V45) | #149 |
| 2026-12-17 | Claude | IR-16 policy parity matrix (ADR-0083, docs); R13 stored alert receipts and alert-account scope (ADR-0084, V44) | #146, #147, #148 |
| 2026-12-17 | Claude | Roadmap R08-R12: late candle closes (ADR-0081), paper precision and stated assumptions, research integrity (sealed cutoff, net daily loss), mode-aware reports, close trace (ADR-0082) | #136–#144 |
| 2026-12-17 | Claude | Daily ideas: after-the-news setup (ADR-0078), buyers vs sellers meter (ADR-0079), morning game plan (ADR-0080); no migration | #134, #135 |
| 2026-12-17 | Claude | Development requirements roadmap, safety and correctness first (tracker: `docs/development-tracker.md`): IR-08 truthful setup grade; IR-06/07 per-part Telegram delivery, safe captions; IR-17/18 discipline profit per mode, durable good day (ADR-0076); IR-14/05 final admission fence, RISK_TOO_SMALL (ADR-0077); IR-10 private re-entry; IR-13 panic keeps stops on unclosed positions; IR-12 one lock for key changes and exchange mode; IR-09 replay decimals as strings; IR-19 opening bell skips gapped windows; IR-02 review provenance (V43); R04 settings keep waiting changes; R05 partial entries recorded and protected; R06 fill accounting; R07 fired ready trades never lost | #115, #116, #118, #120–#133 |
| 2026-12-16 | Claude | Sprint 01.1 fixes: one entry at a time per account, one live trade per market (ADR-0075, V42), future-dated signals refused, swing trail skips feed gaps; sign-out during response decode, honest opening-bell wording | #117, #119 |
| 2026-12-16 | ChatGPT | Sprint 01.1 post-merge validation tests (857 backend, 222 frontend); evidence PR #114 closed unmerged (duplicate report, kept in project files) | #113 |
| 2026-12-16 | Claude | Good-day protection, swing trail and opening bell (ADR-0072–0074, V41) | #111, #112 |
| 2026-12-16 | ChatGPT, fixes by Claude | Sprint 01: designated exchange owner + start-up check (ADR-0068), verified panic closure + kill gate (ADR-0069), one identity per browser session (ADR-0070), owner-only private review inputs (ADR-0071). No migration. | #107, #108, #109, #110 |
| 2026-12-15 | ChatGPT plan / Claude | Sprint 00 baseline validation (no code changes). Sprint 01 not started. | none |
