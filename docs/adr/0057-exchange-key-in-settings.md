# ADR-0057: Delta key in Settings, stored encrypted

**Status:** Accepted (2026-12-14; Phase 4 "per-user encrypted exchange keys", first part)

## Context
The Delta API key and secret have lived only in `.env` (`DELTA_API_KEY`, `DELTA_API_SECRET`). To
change a key (a new IP whitelist, testnet to live, a leaked key) the trader must edit a file on
the server and restart, which also stops the autopilot. The roadmap's Phase 4 asks for exchange
keys per user, encrypted. Naveen chose this over the manual-trading features on 2026-12-14
because he trades only through the autopilot.

Two-step sign-in (ADR-0054) already brought an AES-256-GCM cipher (`SecretCipher`) whose key lives
only in the environment. The final design (TDD) wraps keys with AWS KMS; that comes with the AWS
phase.

## Decision
1. **Settings › Exchange** saves the key and secret (`PUT /api/v1/settings/exchange-key`), shows
   only the last four characters of the key and where the key in use comes from (Settings, `.env`
   or none), and can remove it (`DELETE`). Responses never contain the key or the secret, and
   neither is logged (`ApiKeyPair.toString()` masks both).
2. **Stored encrypted** in table `exchange_api_key` (Flyway V33, one row per account) with the
   same `SecretCipher`. Its environment variable is renamed `TRADEPILOT_ENCRYPTION_KEY`, since it
   now protects more than two-step sign-in; `TRADEPILOT_2FA_KEY` is still read as a fallback, so
   nothing breaks for an existing `.env`. Without a key, saving is off and Settings says why.
3. **Checked with Delta on save.** The app reads the wallet balance (read-only). If Delta refuses
   the key (HTTP 401/403), the previous key is put back and the trader sees what to check. If
   Delta cannot be reached, the key is kept and marked "not checked".
4. **Used at once, no restart.** `common.exchange.StoredApiKeys` is a port the user module
   implements; the Delta adapter's `DeltaKeys` asks it on every signed request (the decrypted key
   is cached in memory for up to a minute and cleared on save or remove). A saved key wins over
   `.env`; with none saved, `.env` is used exactly as before.
5. **Whose key signs.** Phase 2 runs one exchange account (`trading_account` mode `EXCHANGE`, at
   most one). The key of that account signs. When no account trades on the exchange, the newest
   saved key is used (only read calls go out then). If the exchange account has no saved key, no
   other account's key is used: signing falls back to `.env`. A key saved by an account that is
   not the exchange account is stored but neither used nor checked, and the reply says so.

## Alternatives considered
- **Keep `.env` only:** simplest, but every key change needs server access and a restart.
- **AWS KMS envelope encryption now:** the target design, but it needs the AWS account and costs
  money before deployment; the `v1:` prefix on stored values lets a KMS format (`v2:`) replace it
  later without guessing.
- **A separate key just for exchange secrets:** one more value to generate and lose; one
  environment key protecting all stored secrets is easier to keep safe for one operator.
- **Route each user's orders with their own key (full multi-user):** needs the gateway to know
  the user on every call; the port allows it later (Phase 6), but today there is one exchange
  account.

## Consequences
- Losing or changing `TRADEPILOT_ENCRYPTION_KEY` makes the saved key unreadable; the app logs an
  error and falls back to `.env`. Save the key again in Settings.
- A refused key never replaces a working one, so a typo cannot stop the autopilot. For the one
  wallet read during the check, the new key signs any other request that runs at that moment.
- The user module reads `trading_account` (owned by execution) in one query to pick whose key
  signs, instead of taking a compile dependency on execution.

## Amendment 1 (2026-12-16): key changes and the switch to exchange orders take one lock (IR-12)

**Problem.** Changing or removing the owner's saved key checked "paper and no live trades"
(ADR-0068) and then wrote, in two separate statements. A switch to exchange orders could commit
between the two, so the key changed while the account was trading on the exchange. The switch
had the same gap the other way: it checked that a key was set, then wrote the mode.

**Decision.** Both paths take one transaction-scoped PostgreSQL advisory lock
(`ExchangeCredentialLock`, `hashtext('tradepilot:exchange-credentials')`) before they check and
hold it until they commit: `ExchangeKeyRepository.saveIfMutable` / `deleteIfMutable` for the key,
and `TradingAccountService.setMode(EXCHANGE)` (now `@Transactional`). Whichever runs second sees
the first one's result, so a key change that started before a switch is refused after it, and a
switch waits for a key change to finish. Switching to paper does not take the lock: it is always
safe. No migration; the lock ends with the transaction, so a crash never leaves it held.

**Kept.** The early `requireMutable` check in `ExchangeKeyService.save` still answers at once
before the key is encrypted. A key that Delta refuses is still put back to the previous one
without the check, so a refused key never stays in force (ADR-0057 consequences); during that
one wallet read a switch could commit, and the restore then returns to the key the switch was
checked with.

**Limits.** An entry that read "exchange mode" just before a switch to paper can still record its
trade after a key change was checked; the trade then shows up in `requireMutable` for the next
change, and the existing per-account entry lock (ADR-0075) and owner check (ADR-0068) stay as
they were. Evidence: `CredentialChangeLockIT` (real PostgreSQL, both orders of the race) and
`TradingAccountServiceTest.switchToExchangeTakesTheCredentialLockFirst`.
