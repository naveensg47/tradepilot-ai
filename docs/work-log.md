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
| ADR | 0075 |
| Flyway migration | V42 |

_Checked against `master` and open PRs #111/#112 (Claude holds ADR 0072-0074, V41) on 2026-12-16._
**Burned, never reuse:** V37, V38, V39, V40 (reserved by Sprint 01, no migration shipped). Flyway
runs with `outOfOrder` off, so a later V37-V40 file would fail on databases that already have V41.

## In progress

| Who | Branch | Area | ADR | Migration | Status |
| --- | --- | --- | --- | --- | --- |
| ChatGPT | chore/sprint-01-1-validation | Post-merge safety validation and synthetic tests | none | none | open (PR #113) |
| ChatGPT | docs/sprint-01-validation | [Sprint 01.1 evidence](validation/sprint-01.1/README.md) for 9cee086. Exchange rollout on hold pending findings. | none | none | open (PR #114) |

## Done (recent)

| Date | Who | What | PRs |
| --- | --- | --- | --- |
| 2026-12-16 | Claude | Good-day protection, swing trail and opening bell (ADR-0072–0074, V41) | #111, #112 |
| 2026-12-16 | ChatGPT, fixes by Claude | Sprint 01: designated exchange owner + start-up check (ADR-0068), verified panic closure + kill gate (ADR-0069), one identity per browser session (ADR-0070), owner-only private review inputs (ADR-0071). No migration. | #107, #108, #109, #110 |
| 2026-12-15 | ChatGPT plan / Claude | Sprint 00 baseline validation (no code changes). Sprint 01 not started. | none |
