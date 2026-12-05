# ADR-0006: Git workflow: protected master, feature branches, reviewed PRs

**Status:** Accepted (Phase 0)

## Decision
- `master` is the only long-lived branch and the repository default.
- Backend and frontend live in separate top-level folders of this one repository: `backend/` (Spring Boot, Gradle) and `frontend/` (React, TypeScript). Shared docs and local infrastructure stay at the root.
- All work happens on short-lived feature branches that name the side and the phase: `backend/<phase>-<topic>` and `frontend/<phase>-<topic>`, for example `backend/phase-1-websocket-prices` and `frontend/phase-1-price-view`. Cross-cutting changes (docs, CI, compose) use `chore/<topic>`; fixes use `backend/fix-<topic>` or `frontend/fix-<topic>`.
- UI and backend are built side by side in each phase, as separate PRs. A backend PR that adds an API lands first (or together with) the frontend PR that uses it.
- Every change reaches `master` through a pull request. CI must be green, and Naveen reviews, approves and merges. Nobody (Claude included) pushes to `master` directly.
- Commits are small and follow Conventional Commits (`feat:`, `fix:`, `docs:`, `build:`, `ci:`, `chore:`).

## Why
- One repository with two folders keeps API changes and the UI that uses them in step, with one place for docs and issues, while each side keeps its own build, tooling and CI job (CI only runs the side whose folder changed).
- Review before merge is how the team learns the code and catches mistakes; it is also the habit real teams use.
- A single integration branch (trunk-based development) avoids the merge pain of long-lived `develop`/`release` branches, which this project does not need.

## Enforcement
- **Now (no-cost rule):** until Phase 0 is done we use only free and open-source tools. GitHub Free does not enforce branch protection on private repositories, so the workflow is followed by discipline: every change arrives as a PR with green CI, and only Naveen merges.
- **Later (if paid plans are approved):** GitHub branch protection on `master`: require a pull request with 1 approval, require the `build` check, dismiss stale approvals, block force pushes and deletion.
