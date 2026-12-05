# ADR-0006: Git workflow: protected master, feature branches, reviewed PRs

**Status:** Accepted (Phase 0)

## Decision
- `master` is the only long-lived branch and the repository default.
- All work happens on short-lived feature branches named `<phase or type>/<topic>`, for example `phase-1/websocket-prices` or `fix/candle-gap`.
- Every change reaches `master` through a pull request. CI must be green, and Naveen reviews, approves and merges. Nobody (Claude included) pushes to `master` directly.
- Commits are small and follow Conventional Commits (`feat:`, `fix:`, `docs:`, `build:`, `ci:`, `chore:`).

## Why
- Review before merge is how the team learns the code and catches mistakes; it is also the habit real teams use.
- A single integration branch (trunk-based development) avoids the merge pain of long-lived `develop`/`release` branches, which this project does not need.

## Enforcement
- **Now (no-cost rule):** until Phase 0 is done we use only free and open-source tools. GitHub Free does not enforce branch protection on private repositories, so the workflow is followed by discipline: every change arrives as a PR with green CI, and only Naveen merges.
- **Later (if paid plans are approved):** GitHub branch protection on `master`: require a pull request with 1 approval, require the `build` check, dismiss stale approvals, block force pushes and deletion.
