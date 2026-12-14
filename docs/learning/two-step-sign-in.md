# Two-step sign-in (ADR-0054, Phase 4)

## What changed
Settings › Security can switch on two-step sign-in. After your password the app asks for the
six-digit code your authenticator app shows. Each code works once. You get ten recovery codes
for when the phone is lost. Off until you switch it on, and it needs `TRADEPILOT_ENCRYPTION_KEY` (older name `TRADEPILOT_2FA_KEY`) in
`.env` (docs/setup/credentials.md section 8).

## Flow
```
Setup (signed in)
  POST /two-factor/setup   → new 20-byte secret, encrypted (AES-GCM) into user_two_factor
                             ← secret (Base32) + otpauth:// link → QR code → phone
  POST /two-factor/enable  {code}  → TotpCodes.match ✓ → enabled_at, last_used_step
                             ← 10 recovery codes (only SHA-256 stored)

Sign-in
  POST /auth/login {email, password}
     2FA off → tokens
     2FA on  → { codeRequired: true, challenge, challengeExpiresAt }   (LoginChallenges, 5 min)
  POST /auth/login/code {challenge, code}
     6 digits → TOTP for now ±30 s, step > last_used_step (no replay)
     xxxx-xxxx → unused recovery code, then marked used
     wrong → counts against the login lock; 5 wrong → challenge closed, type password again
```

## Concepts
- **TOTP = HMAC(secret, time / 30).** Phone and server share a secret once (the QR code) and
  then compute the same six digits independently. Read `TotpCodes.codeAt` next to RFC 4226
  section 5.3 ("dynamic truncation") to see how 20 bytes of HMAC become six digits.
- **Base32** is used for the secret because people sometimes type it by hand: no 0/O or 1/l.
- **Hash vs encrypt.** Passwords and recovery codes are only ever compared, so we store a hash.
  The TOTP secret must be read back to compute codes, so it is encrypted instead. AES-GCM also
  detects a changed row (authentication tag).
- **Constant-time compare** (`MessageDigest.isEqual`): the response time must not reveal how
  many digits were right.
- **Conditional updates as locks.** `UPDATE ... WHERE last_used_step < :step` and
  `... WHERE used_at IS NULL` let the database decide which of two simultaneous requests wins.
- **A sealed result type** (`LoginResult.SignedIn | CodeNeeded`) makes the controller handle
  both cases; the compiler complains if a new case is added and not handled.

## Explore
- Run `TotpCodesTest`: it checks the RFC 6238 appendix B vectors.
- Put `TRADEPILOT_ENCRYPTION_KEY` in `.env`, start the app, set it up in Settings › Security, then sign
  out and in. Watch the log: `typed the right password; asking for an authenticator code`.
- `TwoFactorFlowIT` drives the whole thing over HTTP and computes codes like a phone would.
