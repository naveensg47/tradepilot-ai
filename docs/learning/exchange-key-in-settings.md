# Delta key in Settings (ADR-0057, Phase 4)

## What changed
Settings › Exchange takes your Delta API key and secret. The app asks Delta for your wallet
balance right away: "Delta accepted the key" means trading works with it. It is stored encrypted,
used from the next request on (no restart), and wins over `.env`. Remove it to go back to `.env`.

## Flow
```
PUT /api/v1/settings/exchange-key {apiKey, apiSecret}
  ExchangeKeyService.save
    clean (trim, letters/digits only) → SecretCipher.encrypt both → exchange_api_key (upsert)
    is it the exchange account's key?  no → "saved, used once this account trades on Delta"
    ExchangeGateway.getBalance("USD")
      ok          → ACCEPTED
      401/403     → put the previous row back → 400 REFUSED
      other error → NOT_CHECKED (kept)

Every signed Delta request
  DeltaSigner.sign → DeltaKeys.current()
    StoredApiKeys.active()  (ExchangeKeyService, decrypted, cached ≤ 1 min)  → Settings key
    else DeltaProperties.credentials()                                      → .env key
```

## Concepts
- **Port and adapter across modules.** The Delta adapter must not depend on the user module, and
  the user module must not depend on Delta. The interface `StoredApiKeys` lives in `common`; the
  user module implements it and the adapter asks for it through `ObjectProvider`, so either side
  can be missing in a test.
- **Encryption, not hashing.** A password is hashed because it only needs comparing. An API
  secret must be read back to sign requests, so it is encrypted (AES-256-GCM, random IV, `v1:`
  prefix). GCM also detects a changed row instead of decrypting it to garbage.
- **Verify before you trust.** Saving makes one read-only call with the new key. A refused key is
  rolled back, so a typo cannot break a running autopilot.
- **Secrets never echo.** The API answers with the last four characters only; `toString()` of
  the key pair and of the request body mask both values, so an accidental log line leaks nothing.

## How to explore
- `ExchangeKeyServiceTest`: save, refusal rollback, unreachable Delta, wrong encryption key.
- `ExchangeKeyFlowIT`: the HTTP flow against PostgreSQL with the exchange mocked; checks the
  database holds no plain key and that `DeltaKeys` switches source.
- In `psql`: `SELECT key_hint, left(api_key_cipher, 12) FROM exchange_api_key;` shows only the
  hint and ciphertext.
