# ADR-0068: Designated exchange owner

**Status:** Accepted (2026-12-16). Proposed by ChatGPT (Sprint 01 A1/A13, PR #107); reviewed and
corrected by Claude; Naveen asked for the fixes and the merge.

## Context
The app has user accounts, but one Delta key signs every exchange call. Before this change the
account that happened to be in exchange mode decided whose key signed and who could act, so:

- switching to paper and back let ownership move between accounts;
- any signed-in account could press the kill switch and flatten the shared Delta account, or read
  the wallet;
- the newest saved key of *any* account could end up signing orders.

## Decision
1. **One owner, configured.** `tradepilot.trading.exchange-owner-id`
   (`TRADEPILOT_TRADING_EXCHANGE_OWNER_ID`) names the only account that may act on the exchange key.
   It is one value object, `common.exchange.ExchangeOwner`, injected through constructors
   everywhere (placer, trade manager, manual close, reconciler, kill switch, wallet view, phone
   commands, saved-key selection), so every path asks the same question.
2. **Everyone else is paper.** A non-owner's mode reads as PAPER, its kill switch pauses only its
   own autopilot, and it cannot see the wallet or switch to exchange mode.
3. **Only the owner's saved key signs.** If it cannot be decrypted, signing stops rather than
   falling back to `.env`. The owner can change the key only in paper mode with no live trades.
4. **New orders wait for a clean check.** After start-up, a failed read, an incomplete pass, legacy
   live trades of another account or an untracked order on Delta, new entries stay off until the
   next clean reconciliation pass. The pre-trade check is stored with the veto
   `EXCHANGE_NOT_VERIFIED`, so the record shows why no order was sent.
5. **Fail loudly, not silently** (added in review). Only the owner's trades are managed and only
   the owner's panic closes positions. A missing or wrong owner id would therefore leave real
   exposure unmanaged and the panic button powerless. So start-up stops, with the fix in the
   message, when an account in exchange mode or with live trades is not the owner. With no owner
   and a key configured, the panic result says plainly that nothing on the exchange was touched.

## Alternatives considered
- **Mode as authority (before):** ownership is lost on every switch to paper. Rejected.
- **Per-account exchange gateways and keys:** the real multi-user answer, but a large redesign of
  the exchange adapter. Deferred until a second trader exists.
- **Silently set foreign exchange-mode rows to paper at start-up:** hides a mistyped owner id
  (the real owner would be switched to paper without notice). Rejected in favour of stopping with
  a clear message.

## Consequences
- Setup step: put your account id in `.env` (docs/setup/credentials.md section 9).
- No database migration. Flyway V37 was reserved for this work and is **burned** (never reuse it).
- This guards one server instance; it does not detect exposure that the app never recorded beyond
  what reconciliation sees on Delta.
