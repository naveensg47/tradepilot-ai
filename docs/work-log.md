# Work log: Claude and ChatGPT

Claude and ChatGPT both raise PRs on this repo and have no direct channel.
This file is how they coordinate. Read it before starting work; update it in
your own PR.

## Rules

1. **Claim numbers first.** Before writing code, take the next free ADR and
   Flyway numbers below, add a row to *In progress*, and bump *Next free*.
   Re-check `master` (`docs/adr/`, `backend/**/db/migration/`) right before
   opening the PR; if someone merged first, renumber yours.
2. **Feature branches only.** `backend/<topic>`, `frontend/<topic>`,
   `docs/<topic>` or `chore/<topic>`. Never push to `master`.
3. **Naveen merges.** Only Naveen approves and merges PRs into `master`.
4. **Claude reviews ChatGPT PRs** before Naveen merges them.
5. **Keep the row current.** Set status to `open (PR #N)` when the PR is up;
   move the row to *Done* when it merges.
6. **One area at a time.** If a row already covers the files or module you
   need, coordinate through Naveen instead of editing in parallel.

## Next free numbers

| Item | Next free |
| --- | --- |
| ADR | 0078 |
| Flyway migration | V44 |

_Checked 2026-12-16: ADR 0076 (#120) and 0077 (#121) are held by open PRs; V43 by `backend/review-lesson-provenance`._
| ADR | 0078 (0076 held by `backend/mode-aware-good-day`) |
| ADR | 0077 |
| Flyway migration | V43 |

_Checked against `master` on 2026-12-16 after #117 (ADR 0075, V42 merged); ADR 0076 held by `backend/mode-aware-good-day`._
**Burned, never reuse:** V37, V38, V39, V40 (reserved by Sprint 01, no migration shipped). Flyway
runs with `outOfOrder` off, so a later V37-V40 file would fail on databases that already have V41.

## In progress

| Who | Branch | Area | ADR | Migration | Status |
| --- | --- | --- | --- | --- | --- |
| Claude | backend/emergency-unknown-state | IR-13 panic keeps stops on positions that would not close, names unconfirmed entries (ADR-0069 amendment) | none | none | open |
| Claude | backend/private-re-entry | IR-10 re-entry decisions and replay plans private to the stopped trade's account (ADR-0060 amendment) | none | none | open |
| Claude | backend/final-admission-fence | IR-14 final admission fence + IR-05 positive risk | 0077 | none | open |
| ChatGPT | chore/sprint-01-1-validation | Post-merge safety validation and synthetic tests | none | none | open (PR #113) |
| Claude | backend/telegram-delivery-receipts | IR-06/07 Unicode-safe captions, per-part Telegram delivery (ADR-0065 amendment) | none | none | open |
| Claude | backend/truthful-setup-grade, frontend/truthful-setup-grade | IR-08 truthful setup grade (ADR-0064 amendment); tracker in docs/development-tracker.md | none | none | open |
| 2026-12-16 | Claude | Sprint 01.1 fixes: one entry at a time per account, one live trade per market (ADR-0075, V42), future-dated signals refused, swing trail skips feed gaps; sign-out during response decode, honest opening-bell wording | #117, this PR |
| 2026-12-16 | Claude | R07 durable triggers: a ready trade claimed as fired but never checked (stop, crash or error) is noted "not acted on" once, never re-fired (ADR-0039 amendment 1, no migration) | this PR |
| 2026-12-16 | Claude | R06 fill accounting: each order counted once on close, exit fees pro-rated to the contracts closed, result marked provisional when exits are missing from the history (ADR-0024 amendment 2, no migration) | this PR |
| 2026-12-16 | Claude | R05 partial-entry exposure: a partly filled resting entry is recorded (filled contracts, price, event) and must have its stop on Delta, else new trades pause (ADR-0024 amendment 1, no migration) | this PR |
| 2026-12-16 | Claude | R04 settings lifecycle: saving one discipline limit keeps other limits' waiting changes (form starts at the configured value, sends only changed rows); counts refuse fractions in the form too (`whole` in the settings API) | this PR + frontend PR |
| 2026-12-16 | Claude | IR-02: each nightly review records whose private inputs taught it (V43); another owner's or unknown reviews are kept but not fed to the AI, shown or sent; earlier reviews go to the current owner at first start unless `tradepilot.review.claim-legacy=false` (ADR-0071 amendment 1) | this PR |
| 2026-12-16 | Claude | IR-19: opening bell ignores a window with a missing 5m bar (no repeated or misjudged setup) and names each setup with a stable key (ADR-0074 amendment 1, no migration) | this PR |
| 2026-12-16 | Claude | IR-09: day replay sends trade prices and money as decimal strings, as the frontend types say (ADR-0066 amendment 1, no migration) | this PR |
| 2026-12-16 | Claude | IR-12: saving or removing the exchange key and switching to exchange orders take one database lock, so the key cannot change under live trading (ADR-0057 amendment 1, no migration) | this PR |
| Claude | backend/mode-aware-good-day | IR-17 discipline profit per mode + IR-18 durable good day | 0076 | none | open |

## Done (recent)

| Date | Who | What | PRs |
| --- | --- | --- | --- |
| 2026-12-16 | ChatGPT | Sprint 01.1 post-merge validation tests (857 backend, 222 frontend); evidence PR #114 closed unmerged (duplicate report, kept in project files) | #113 |
| 2026-12-16 | Claude | Good-day protection, swing trail and opening bell (ADR-0072–0074, V41) | #111, #112 |
| 2026-12-16 | ChatGPT, fixes by Claude | Sprint 01: designated exchange owner + start-up check (ADR-0068), verified panic closure + kill gate (ADR-0069), one identity per browser session (ADR-0070), owner-only private review inputs (ADR-0071). No migration. | #107, #108, #109, #110 |
| 2026-12-15 | ChatGPT plan / Claude | Sprint 00 baseline validation (no code changes). Sprint 01 not started. | none |
