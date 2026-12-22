# ADR-0018: Browser session: access token in memory, refresh token in localStorage

**Status:** Accepted (Phase 2a, 2026-12-07)

## Context
The backend issues a 15-minute JWT access token and a 14-day, single-use refresh token, both in
the response body (ADR-0009). AI Insights is the first page that needs them. The web app has to
decide where to keep the tokens and how to renew them without the user noticing.

## Decision
- **Access token: in memory only.** It never touches storage, disappears with the tab, and is
  renewed 30 seconds before it expires.
- **Refresh token: localStorage**, so a reload or a new tab stays signed in.
- **Single-flight refresh.** When several requests find the token expired at the same time, they
  share one refresh call. Two parallel refreshes would spend the single-use token twice, and the
  backend's reuse detection would end the session.
- **One retry on 401.** An authenticated call that gets 401 refreshes once and retries. If that
  fails, the session is cleared and the protected routes send the user to `/login`, then back to
  the page they asked for.
- **Network errors keep the session**, so a short outage does not sign the user out.

## Alternatives
- **Refresh token in an httpOnly, SameSite=Strict cookie.** JavaScript cannot read the cookie at
  all, which is the strongest protection against cross-site scripting (XSS). It needs backend
  changes: set and clear the cookie, add CSRF protection on `/auth/refresh`, and a cookie path. It
  also changes the API contract that Postman and future mobile or Telegram clients use. This is
  planned for Phase 4, when real users and per-user exchange keys arrive.
- **Both tokens in localStorage:** simplest, but an XSS bug would leak a working access token
  directly.
- **Both in memory:** safest, but every reload would sign the user out.

## Consequences
- An XSS bug could still read the refresh token. Rotation with reuse detection limits the damage:
  the first replay revokes the whole session. React escapes all rendered text, and the app renders
  no HTML from the API.
- Phase 4 moves the refresh token to an httpOnly cookie behind the same `session` module, so pages
  do not change.

## Amendment 1 (2026-12-21): an outage is not a sign-out (R02, U14)

Before this, any refresh answer that was not 200 counted as a refusal, so a backend restart (the
dev proxy answers 5xx while the backend is down) signed the trader out and deleted the stored
refresh token, and a page reload during the restart sent them to the sign-in page.

- Only **400, 401 and 403** from `/auth/refresh` or `/auth/me` mean "the server said no": the
  session is cleared and the user signs in again.
- Anything else (no answer, 5xx, a proxy error) is an **outage**: the refresh token is kept, and a
  reload shows "Can't reach the TradePilot server right now. You are still signed in and nothing
  was changed" with **Try again**, instead of the sign-in page.
- The resume stays fenced by the session generation, so a late answer for an old session cannot
  sign anyone in after a sign-out or an account switch (tested).

Alternative considered: retrying automatically in the background. Rejected for now: a visible
Try again is simpler, tells the trader what is happening, and never hides a long outage.
