# ADR-0054: Two-step sign-in with an authenticator app

**Status:** Accepted (2026-12-14; Phase 4, builds on ADR-0009 security baseline)

## Context
The app can now place and close real orders, flip the kill switch and (from the phone) close
everything. Anyone with Naveen's password could do the same. Passwords leak through reuse and
phishing far more often than through brute force, so the roadmap's Phase 4 asks for a second
factor before the app is ever reachable from outside a laptop.

## Decision
1. **TOTP (RFC 6238) from any authenticator app.** Six digits, 30-second steps, HMAC-SHA1, one
   step of clock drift either side. Works offline and with Google Authenticator, Microsoft
   Authenticator, 2FAS, Aegis, 1Password. Implemented in ~100 lines (`TotpCodes`) with the RFC
   test vectors, instead of a library.
2. **Setup is two steps.** `POST /api/v1/auth/two-factor/setup` returns a new secret and the
   `otpauth://` link for a QR code; nothing changes at sign-in until `POST .../enable` gets one
   correct code. That proves the phone has it, so nobody locks themselves out by a bad scan.
3. **Sign-in becomes password, then code.** `POST /api/v1/auth/login` returns
   `{codeRequired, challenge, challengeExpiresAt}` instead of tokens when it is on. The client
   sends the challenge and the code to `POST /api/v1/auth/login/code` (public, like login).
   Challenges live 5 minutes, in memory only (a restart just asks for the password again), are
   stored as SHA-256, and close after 5 wrong codes. Wrong codes also count against the existing
   per-email login lock, so password and code guesses share one budget.
4. **Each code works once.** The last accepted 30-second step is stored and a conditional SQL
   update refuses that step or an earlier one, so a code seen over a shoulder cannot be replayed.
5. **Secret encrypted at rest.** The server must read the secret back, so it cannot be hashed.
   It is stored AES-256-GCM encrypted (`v1:` + Base64(IV + ciphertext)) with `TRADEPILOT_2FA_KEY` (renamed `TRADEPILOT_ENCRYPTION_KEY` by ADR-0057; the old name still works)
   from `.env` (credentials.md section 8). Without a key it simply cannot be switched on; a bad
   key stops start-up. Per-user exchange keys (later, with AWS KMS) can reuse the same idea.
6. **Ten one-time recovery codes**, shown once at enable, stored as SHA-256. They do not depend
   on the encryption key, so they still work if the key is lost.
7. **Switching it off needs the password and a code** (or a recovery code), so neither a stolen
   session nor a stolen phone alone can remove it. Off by default; Settings › Security switches
   it on.

Tables (Flyway V31): `user_two_factor`, `user_recovery_code`.

## Alternatives considered
- **SMS or email codes:** SIM swaps and mailbox takeovers are the attacks this is meant to stop,
  and both need a paid or external sender. Rejected.
- **Passkeys / WebAuthn:** stronger and phishing-proof, but needs HTTPS on a real domain and
  per-device registration; worth adding after the AWS deployment (Phase 6), next to TOTP.
- **A TOTP library (e.g. `dev.samstevens.totp`):** small, but the algorithm is short and the RFC
  vectors make our own easy to trust, with one less dependency to keep up to date.
- **Telegram as the second factor:** the bot is optional and a single chat; an outage would lock
  the trader out.
- **Storing challenges in the database:** survives a restart, but adds a table for something
  that lives 5 minutes. Memory is enough for one backend instance (same as the login limiter).

## Consequences
- Naveen must generate `TRADEPILOT_2FA_KEY` once and never change it while it is in use.
- The login response now has two shapes; the frontend checks `codeRequired`.
- Recovery codes are the only way back if both the phone and the key are lost.
