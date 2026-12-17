# Commercial expansion: readiness checklist (R19)

**Status:** Deferred. R19 says to defer onboarding and commercial operations until a separate
readiness review. Nothing here is built. This page records where the app stands today against
R19's acceptance line, so that a later review starts from facts, not memory.

Acceptance (R19): independent accounts, revocation, compliance and operational readiness.

## Where the app stands (2026-12-17)

| Area | Today | Gap before other people could use it |
| --- | --- | --- |
| Sign-up | `POST /api/v1/auth/signup` is off by default (`tradepilot.security.signup-enabled=false`) | Invitations or self sign-up with e-mail checks; terms acceptance |
| Exchange account | One exchange owner per install (ADR-0068). Start-up refuses an EXCHANGE-mode account that is not the owner | One exchange key per account, held apart, with its own reconciliation, panic and limits |
| AI reads and plans | Shared: one read per close for every account; scorecard and baseline reports are shared (ADR-0060 amendment, R16) | Per-account cost limits and AI budgets if accounts pay; who sees whose reads |
| Alerts | One Telegram chat. Only the alert account changes alert switches (R13, ADR-0084) | A chat per account, its own receipts and commands, no cross-account data (U15) |
| Discipline and risk | Per account, separate per mode (IR-17) | Already per account; needs limits an operator cannot loosen for a customer |
| Private data | Notes, learning proposals (R17) and the nightly review inputs are owner or account scoped | A data-protection review: export, deletion, retention |
| Revocation | Refresh tokens rotate and a reused token revokes its whole sign-in family; panic and pause are per account | Admin revoke of a user, key revoke on account close, audit of admin actions |
| Compliance | None. The app is a personal tool and makes no profit promise | Legal advice for each country before offering trading automation to others; risk disclosures; record keeping |
| Operations | Runs on the owner's machine; logs only; Testcontainers ITs; CI on PRs | Hosting, backups, monitoring and alerting, on-call, incident runbooks, status page, support |

## Order of work if the review goes ahead
1. A written decision by Naveen to offer the app to others, and legal advice for where it would be
   offered. Nothing below starts without it.
2. Per-account exchange ownership (lift ADR-0068's single owner) with its own reconciliation and
   panic, proven on testnet.
3. Per-account alerts and AI budgets.
4. Admin, revocation and audit.
5. Hosting and operations.

## Not doing now
No onboarding screens, billing or multi-tenant hosting are built in R19, as the requirement says.
