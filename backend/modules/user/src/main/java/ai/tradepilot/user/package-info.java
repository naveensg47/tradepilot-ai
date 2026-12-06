/**
 * User: accounts and authentication. Owns tables {@code app_user} and {@code refresh_token}.
 *
 * <ul>
 *   <li>{@code ai.tradepilot.user}: the account model and its repository
 *   <li>{@code ai.tradepilot.user.auth}: sign-up, login, JWT access tokens, refresh tokens
 *   <li>{@code ai.tradepilot.user.web}: the {@code /api/v1/auth} HTTP endpoints
 * </ul>
 *
 * <p>Later phases add TOTP 2FA, Google sign-in, encrypted exchange keys and preferences here (TDD
 * section 4). The HTTP security rules themselves live in the {@code app} module, which assembles
 * every module's endpoints.
 */
package ai.tradepilot.user;
