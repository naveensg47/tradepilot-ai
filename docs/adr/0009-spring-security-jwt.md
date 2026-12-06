# ADR-0009: Spring Security with JWT access tokens and rotating refresh tokens

**Status:** Accepted (security baseline, before user-facing trading features)

## Context
Until now every endpoint was open. Before any account, exchange key or order API exists, the
application needs a standard, well-reviewed way to know who is calling and what they may do. The
TDD (section 10.1) asks for Spring Security, short-lived JWT access tokens, rotating refresh
tokens, rate-limited login, TOTP 2FA and Google sign-in. The clients are a React single-page app
and, later, a Telegram bot.

## Decision
- **Spring Security** as an **OAuth 2.0 resource server** (RFC 6750 bearer tokens). Every request
  carries `Authorization: Bearer <JWT>`; Spring verifies it with `NimbusJwtDecoder`.
- **Access token**: JWT signed with **HS256**, 15 minute lifetime, claims `sub` (user id), `email`,
  `roles`, `iss`, `iat`, `exp`, `jti`. The decoder accepts HS256 only and checks issuer and expiry.
  The key comes from `TRADEPILOT_JWT_SECRET` (>= 32 bytes); startup fails without it, except in the
  `local` profile, which uses a random per-run key.
- **Refresh token**: 256-bit random opaque value, stored only as a SHA-256 hash in `refresh_token`,
  14 days, **single use**. Each refresh revokes the old token and issues a new one in the same
  *family*. Presenting a used token revokes the whole family (OAuth 2.0 Security BCP, RFC 9700
  section 4.14).
- **Passwords**: `DelegatingPasswordEncoder` (BCrypt by default; the `{bcrypt}` prefix lets us move
  to Argon2 later without resetting passwords). Minimum 12 characters, maximum 72 bytes (BCrypt's
  limit) per NIST SP 800-63B. Unknown emails still run one hash so timing does not reveal accounts.
- **Brute force**: 5 failed logins per email lock it for 15 minutes (HTTP 429 + `Retry-After`).
- **Rules in one place**: `SecurityConfiguration` in the app module. Deny by default. Public:
  `/actuator/health`, `/actuator/info`, `POST /api/v1/auth/{signup,login,refresh,logout}`,
  `GET /api/v1/market/**` (public exchange prices, no user data). Stateless; CSRF off because no
  cookie authenticates a request; CSP `default-src 'none'` because the API only returns JSON.
- **Sign-up** is off by default (`TRADEPILOT_SIGNUP_ENABLED`), on in the `local` profile.

## Alternatives
- **Server-side sessions (JSESSIONID cookie)**: simplest for one browser app, but needs CSRF
  protection and sticky or shared sessions, and suits the Telegram bot and future services poorly.
- **External identity provider (Keycloak, Auth0, Cognito)**: best long-term for SSO, but another
  server to run (Keycloak) or a paid tier, against the no-cost rule. The resource-server setup chosen
  here is the same one used with an external IdP, so switching later only changes the decoder.
- **RS256 (asymmetric) signing**: needed when other services verify tokens without being able to
  issue them. With one deployable that both issues and verifies, HS256 is simpler and equally safe.
  Revisit when a module is split out (ADR-0001).
- **Long-lived JWT without refresh tokens**: cannot be revoked, so a stolen token stays valid.

## Consequences
- New endpoints are protected automatically; making one public is a deliberate edit to
  `SecurityConfiguration`, visible in review.
- Login counters are in memory: correct for one instance, moves to Redis when there are several.
- Refresh tokens are returned in the JSON body for now. When the web UI gets a login screen, the
  refresh token moves to an `HttpOnly; Secure; SameSite=Strict` cookie so page scripts cannot read it.
- `/actuator/prometheus` now needs a token; a scrape credential is added with monitoring (deployment phase).
- Still to come, as planned in the TDD: TOTP 2FA, Google sign-in, admin bootstrap, and encrypted
  exchange keys (AWS KMS).
