# ADR-0070: One identity per browser session

**Status:** Accepted (2026-12-16). Proposed by ChatGPT (Sprint 01 H5/M3, PR #109); reviewed and
corrected by Claude; Naveen asked for the fixes and the merge.

## Context
Signing out and in as someone else, or a refresh that answered late, could leave the previous
account's data on screen: one TanStack Query cache served every account, a slow token refresh could
store tokens after a sign-out, and a request retried after a refresh could run as the new account.

## Decision
1. **Generation counter.** Every sign-in, sign-out and account change bumps `session.generation`.
   A refresh, `/me` lookup or request retry that started under an older generation is dropped
   instead of applied.
2. **Fresh cache per identity.** The router and the Query client are keyed on the generation, so a
   change of account remounts the protected UI with an empty cache.
3. **Refresh token stays in localStorage** (changed in review). Moving it to sessionStorage would
   make every new tab, and the installed phone Panic page, ask for the password and 2FA code before
   the panic button can be pressed. Instead:
   - a random sign-in id (`tradepilot.sessionId`) is stored with the token. Another tab signing out
     signs this tab out; another tab signing in (maybe as someone else) reloads this tab;
   - refreshes in different tabs take turns through the Web Locks API, so two tabs never spend the
     same single-use refresh token (the server would treat that as theft and end the session).

## Alternatives considered
- **sessionStorage per tab** (first version of #109): strongest isolation, but breaks the phone
  Panic page and new tabs. Rejected for a single-trader app whose emergency path matters most.
- **HttpOnly refresh cookie:** better against script theft, but needs backend cookie, CSRF and
  CORS work. A possible later step.

## Consequences
- No forced sign-out on deploy.
- Browsers without Web Locks fall back to the old single-tab single-flight.
- Flyway V39 was reserved for this work and is **burned** (never reuse it).
