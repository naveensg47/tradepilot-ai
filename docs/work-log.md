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
| ADR | 0072 |
| Flyway migration | V41 |

_Checked against `master` on 2026-12-15._

## In progress

| Who | Branch | Area | ADR | Migration | Status |
| --- | --- | --- | --- | --- | --- |
| ChatGPT | backend/account-execution-scope | Sprint 01 A1/A13: execution authority, risk emergency authorization, user credential ownership | 0068 | V37 (reserved; use only if needed) | open (PR #107) |

| ChatGPT | backend/emergency-verification | A5 | 0069 | V38 reserved | in progress |

| ChatGPT | frontend/session-isolation | H5/M3 | 0070 | V39 reserved | in progress |

| ChatGPT | backend/private-review-isolation | A10 | 0071 | V40 reserved | in progress |

## Done (recent)

| Date | Who | What | PRs |
| --- | --- | --- | --- |
| 2026-12-15 | ChatGPT plan / Claude | Sprint 00 baseline validation (no code changes). Sprint 01 not started. | none |
