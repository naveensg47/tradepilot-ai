package ai.tradepilot.user.auth;

import ai.tradepilot.user.AppUser;
import ai.tradepilot.user.UserRepository;
import ai.tradepilot.user.UserRole;
import ai.tradepilot.user.UserStatus;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Use cases for signing up, logging in, refreshing and logging out.
 *
 * <p>Design notes:
 *
 * <ul>
 *   <li>Passwords are checked with Spring Security's {@link PasswordEncoder} (BCrypt), never
 *       compared or stored as plain text.
 *   <li>An unknown email still runs one password hash, so response time does not reveal which
 *       emails have accounts (timing attack).
 *   <li>Refresh tokens rotate on every use. Presenting an already-used token means a copy leaked,
 *       so the whole login session is revoked (OAuth 2.0 Security BCP, refresh token rotation).
 * </ul>
 */
@Service
public class AuthService {

  private static final Logger log = LoggerFactory.getLogger(AuthService.class);

  /** BCrypt only reads the first 72 bytes; longer passwords would be silently truncated. */
  static final int MAX_PASSWORD_BYTES = 72;

  /** NIST SP 800-63B: length matters more than character classes. */
  static final int MIN_PASSWORD_CHARS = 12;

  private final UserRepository users;
  private final RefreshTokenRepository refreshTokens;
  private final PasswordEncoder passwordEncoder;
  private final AccessTokenIssuer accessTokenIssuer;
  private final LoginAttemptLimiter loginLimiter;
  private final SecurityProperties settings;
  private final Clock clock;

  /** Hash of a random password, checked against when the email is unknown (equal timing). */
  private final String dummyHash;

  /**
   * @param users account storage
   * @param refreshTokens refresh token storage
   * @param passwordEncoder hashes and verifies passwords
   * @param accessTokenIssuer mints JWT access tokens
   * @param loginLimiter brute-force protection
   * @param settings security settings
   * @param clock time source
   */
  public AuthService(
      UserRepository users,
      RefreshTokenRepository refreshTokens,
      PasswordEncoder passwordEncoder,
      AccessTokenIssuer accessTokenIssuer,
      LoginAttemptLimiter loginLimiter,
      SecurityProperties settings,
      Clock clock) {
    this.users = users;
    this.refreshTokens = refreshTokens;
    this.passwordEncoder = passwordEncoder;
    this.accessTokenIssuer = accessTokenIssuer;
    this.loginLimiter = loginLimiter;
    this.settings = settings;
    this.clock = clock;
    this.dummyHash = passwordEncoder.encode(OpaqueTokens.generate());
  }

  /**
   * Creates an account with role {@link UserRole#USER}.
   *
   * @param email email as typed
   * @param password plain-text password, hashed before storage
   * @return the new account
   * @throws AuthException when sign-up is off, the email is taken or the password is too weak
   */
  public AppUser signup(String email, String password) {
    if (!settings.signupEnabled()) {
      throw new AuthException(AuthException.Reason.SIGNUP_DISABLED, "Sign-up is disabled.");
    }
    checkPasswordPolicy(password);
    String normalised = AppUser.normaliseEmail(email);
    AppUser user =
        new AppUser(
            UUID.randomUUID(),
            normalised,
            passwordEncoder.encode(password),
            UserRole.USER,
            UserStatus.ACTIVE,
            clock.instant());
    try {
      users.insert(user);
    } catch (DuplicateKeyException e) {
      throw new AuthException(AuthException.Reason.EMAIL_TAKEN, "Email is already registered.");
    }
    log.info("User {} signed up", user.id());
    return user;
  }

  /**
   * Verifies email and password and starts a new login session.
   *
   * @param email email as typed
   * @param password plain-text password
   * @return a fresh access token and refresh token
   * @throws AuthException on bad credentials, a disabled account or too many failures
   */
  @Transactional
  public AuthTokens login(String email, String password) {
    String normalised = AppUser.normaliseEmail(email);
    loginLimiter.checkAllowed(normalised);
    AppUser user = users.findByEmail(normalised).orElse(null);
    String hash = user != null ? user.passwordHash() : dummyHash;
    boolean passwordOk = passwordEncoder.matches(password, hash);
    if (user == null || !passwordOk || !user.isActive()) {
      loginLimiter.recordFailure(normalised);
      log.info("Failed login for {}", normalised);
      throw new AuthException(
          AuthException.Reason.INVALID_CREDENTIALS, "Invalid email or password.");
    }
    loginLimiter.recordSuccess(normalised);
    log.info("User {} logged in", user.id());
    return issueTokens(user, UUID.randomUUID());
  }

  /**
   * Exchanges a refresh token for a new token pair and revokes the old refresh token.
   *
   * <p>{@code noRollbackFor}: when reuse is detected, the family revocation must be committed even
   * though the method then throws.
   *
   * @param rawToken refresh token as sent by the client
   * @return a new access token and refresh token in the same session
   * @throws AuthException when the token is unknown, expired, revoked or its user is disabled
   */
  @Transactional(noRollbackFor = AuthException.class)
  public AuthTokens refresh(String rawToken) {
    Instant now = clock.instant();
    RefreshToken token =
        refreshTokens.findByHash(OpaqueTokens.sha256(rawToken)).orElseThrow(this::invalidRefresh);
    if (token.isRevoked() || !refreshTokens.revoke(token.id(), now)) {
      int revoked = refreshTokens.revokeFamily(token.familyId(), now);
      log.warn(
          "Refresh token reuse for user {}: revoked session {} ({} token(s))",
          token.userId(),
          token.familyId(),
          revoked);
      throw invalidRefresh();
    }
    if (token.isExpired(now)) {
      log.debug("Expired refresh token presented for user {}", token.userId());
      throw invalidRefresh();
    }
    AppUser user = users.findById(token.userId()).filter(AppUser::isActive).orElse(null);
    if (user == null) {
      refreshTokens.revokeFamily(token.familyId(), now);
      log.info("Refresh refused: user {} is missing or disabled", token.userId());
      throw invalidRefresh();
    }
    log.debug("Rotated refresh token for user {}", user.id());
    return issueTokens(user, token.familyId());
  }

  /**
   * Ends the login session the refresh token belongs to. Unknown tokens are ignored, so logout
   * never fails and reveals nothing.
   *
   * @param rawToken refresh token as sent by the client
   */
  @Transactional
  public void logout(String rawToken) {
    refreshTokens
        .findByHash(OpaqueTokens.sha256(rawToken))
        .ifPresent(token -> {
          refreshTokens.revokeFamily(token.familyId(), clock.instant());
          log.info("User {} logged out", token.userId());
        });
  }

  /** Issues an access token and a new refresh token in the given session family. */
  private AuthTokens issueTokens(AppUser user, UUID familyId) {
    Instant now = clock.instant();
    String rawRefresh = OpaqueTokens.generate();
    RefreshToken refresh =
        new RefreshToken(
            UUID.randomUUID(),
            user.id(),
            familyId,
            OpaqueTokens.sha256(rawRefresh),
            now,
            now.plus(settings.refreshTokenTtl()),
            null);
    refreshTokens.insert(refresh);
    AccessTokenIssuer.IssuedToken access = accessTokenIssuer.issue(user);
    return new AuthTokens(access.value(), access.expiresAt(), rawRefresh, refresh.expiresAt());
  }

  /** Rejects passwords that are too short, or too long for BCrypt. */
  private static void checkPasswordPolicy(String password) {
    if (password == null || password.codePointCount(0, password.length()) < MIN_PASSWORD_CHARS) {
      throw new AuthException(
          AuthException.Reason.WEAK_PASSWORD,
          "Password must be at least %d characters.".formatted(MIN_PASSWORD_CHARS));
    }
    if (password.getBytes(StandardCharsets.UTF_8).length > MAX_PASSWORD_BYTES) {
      throw new AuthException(
          AuthException.Reason.WEAK_PASSWORD,
          "Password must be at most %d bytes.".formatted(MAX_PASSWORD_BYTES));
    }
  }

  /** Builds the one error returned for every refresh failure. */
  private AuthException invalidRefresh() {
    return new AuthException(
        AuthException.Reason.INVALID_REFRESH_TOKEN, "Refresh token is invalid or expired.");
  }
}
