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

_Checked against `master` and the open PRs #107-#110 (ChatGPT holds ADR 0068-0071, V37-V40) on 2026-12-16._

## In progress

| Who | Branch | Area | ADR | Migration | Status |
| --- | --- | --- | --- | --- | --- |
| Claude | `backend/opening-bell-good-day-swing-trail`, `frontend/opening-bell-good-day` | Protect a good day (risk/discipline), swing-point trailing stop (execution/manager), opening-bell setup (signal/openingbell, AI read) | 0072, 0073, 0074 | V41 | open (PR #111 backend) |

## Done (recent)

| Date | Who | What | PRs |
| --- | --- | --- | --- |
| 2026-12-15 | ChatGPT plan / Claude | Sprint 00 baseline validation (no code changes). Sprint 01 not started. | none |
