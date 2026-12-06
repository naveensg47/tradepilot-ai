# Learning guide: security baseline and database migrations

This step adds login and protects the API with Spring Security, and makes every database table
explain why it exists. Decisions and alternatives: [ADR-0009](../adr/0009-spring-security-jwt.md)
(security) and [ADR-0010](../adr/0010-flyway-schema-and-table-docs.md) (schema).

## 1. What got built, in the order to read it

| Step | Where | What to look at |
|---|---|---|
| 1 | `app/src/main/resources/db/migration/V3__*.sql`, `V4__*.sql` | `COMMENT ON TABLE`, a foreign key, unique and check constraints |
| 2 | `modules/user/.../AppUser.java`, `auth/RefreshToken.java` | The "Table ... Why it exists" Javadoc on each mapped record |
| 3 | `JdbcUserRepository`, `JdbcRefreshTokenRepository` | `JdbcClient` with named parameters; the atomic `UPDATE ... WHERE revoked_at IS NULL` |
| 4 | `auth/AuthService.java` | Login, refresh rotation and reuse detection, logout |
| 5 | `auth/JwtKeys`, `auth/AccessTokenIssuer`, `auth/AuthConfiguration` | How a JWT is signed and how Spring verifies it |
| 6 | `app/.../security/SecurityConfiguration.java` | The filter chain: what is public, what needs a token |
| 7 | `user/web/AuthController`, `AuthExceptionHandler` | HTTP contract and RFC 7807 errors |
| 8 | Tests: `AuthServiceTest`, `SecurityConfigurationTest`, `AuthFlowIT`, `SchemaDocumentationIT` | One test per layer |

## 2. Concepts

**Authentication vs authorisation.** Authentication answers "who are you?" (login, token check).
Authorisation answers "may you do this?" (`authorizeHttpRequests` rules, roles).

**How Spring Security works.** Every HTTP request passes through a chain of servlet filters before
reaching a controller. `BearerTokenAuthenticationFilter` reads `Authorization: Bearer ...`, asks the
`JwtDecoder` to verify it, and stores the result in the `SecurityContext`. The
`AuthorizationFilter` then applies the rules from `SecurityConfiguration`. A missing or bad token
ends the request with 401 before your controller runs. Turn on `logging.level.org.springframework.security=TRACE`
to watch each filter.

**JWT (JSON Web Token).** Three Base64URL parts: header, claims, signature. Paste one into
https://jwt.io to see it is *signed, not encrypted*: anyone can read the claims, nobody can change
them without the key. Hence: no secrets in claims, and a short lifetime because a JWT cannot be
revoked before it expires.

**Refresh token rotation.** The long-lived credential is an opaque random string the server can
revoke. Each use swaps it for a new one. If an old one comes back, two parties hold copies, so the
server revokes the whole session (the *family*). Try it: section 4, step 5.

**Password hashing.** BCrypt is deliberately slow (about 80 ms) and salted, so a leaked table is
expensive to crack. SHA-256 is fine for refresh tokens because they are already 256 random bits:
there is nothing to guess.

**Why CSRF is off.** CSRF tricks a browser into sending a request with cookies it attaches
automatically. Our API ignores cookies and needs an `Authorization` header that another site cannot
add. It must be turned back on if a cookie ever authenticates requests.

**Deny by default.** `anyRequest().authenticated()` is the last rule, so a new endpoint is protected
unless someone deliberately makes it public.

**Flyway.** On startup Flyway compares `db/migration` with table `flyway_schema_history` and runs
any new `V<n>__*.sql` in order, once. Never edit an applied file: Flyway checks a checksum and
refuses to start. A change is always a new migration (that is why V3 adds comments to V1's table).

## 3. Patterns used
- **Stereotypes + component scanning** (ADR-0013): `AuthService` is a `@Service`, the JDBC classes are `@Repository`; `AuthConfiguration` and `SecurityConfiguration` only build third-party objects.
- **Repository pattern** and **fakes in tests**: `InMemoryStores` lets `AuthServiceTest` check rotation logic without a database.
- **Fail fast**: `JwtKeys` stops startup on a missing or short key instead of running insecurely.
- **Uniform errors**: one vague message for every login failure so attackers learn nothing.

## 4. Run and explore it
```bash
docker compose up -d
cd backend && ./gradlew :app:bootRun --args='--spring.profiles.active=local'
```
1. Sign up: `curl -i -H 'Content-Type: application/json' -d '{"email":"me@example.com","password":"correct horse battery"}' localhost:8080/api/v1/auth/signup`
2. Log in (same body) at `/api/v1/auth/login`. Copy `accessToken` and `refreshToken`.
3. `curl -i localhost:8080/api/v1/auth/me` returns 401. Add `-H "Authorization: Bearer <accessToken>"`: 200.
4. Refresh: `curl -H 'Content-Type: application/json' -d '{"refreshToken":"<refreshToken>"}' localhost:8080/api/v1/auth/refresh`
5. Run step 4 again with the *old* refresh token: 401, and the log shows `Refresh token reuse ... revoked session`. The new token is now dead too.
6. Six wrong passwords in a row: the sixth answer is 429 with `Retry-After`.
7. In IntelliJ's Database tool window (or `psql`, `\dt+`), see the `Why:` comment on every table, and `{bcrypt}$2a$...` in `app_user.password_hash`.

## 5. Exercises
- Add a migration `V5__...sql` that creates a table without a comment and run `./gradlew build` in CI (or locally with Docker): watch `SchemaDocumentationIT` fail.
- Change `access-token-ttl` to `30s`, log in, wait, call `/me`: 401 with `WWW-Authenticate: Bearer error="invalid_token"`.
- Read `SecurityConfigurationTest.forgedExpiredOrForeignTokensAreRejected` and add a case for a token with no `exp` claim.
