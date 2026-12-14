package ai.tradepilot.user.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import ai.tradepilot.user.AppUser;
import ai.tradepilot.user.UserStatus;
import com.nimbusds.jose.jwk.source.ImmutableSecret;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import javax.crypto.SecretKey;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtIssuerValidator;
import org.springframework.security.oauth2.jwt.JwtTimestampValidator;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

/**
 * Behaviour of sign-up, login, refresh rotation and logout, using real BCrypt and real JWT signing
 * with in-memory repositories.
 */
class AuthServiceTest {

  private static final String PASSWORD = "correct horse battery";

  private final MutableClock clock = new MutableClock(Instant.parse("2026-12-05T10:00:00Z"));
  private final InMemoryStores.Users users = new InMemoryStores.Users();
  private final InMemoryStores.Tokens tokens = new InMemoryStores.Tokens();
  private final PasswordEncoder encoder =
      PasswordEncoderFactories.createDelegatingPasswordEncoder();
  private final SecurityProperties.Jwt jwtSettings =
      new SecurityProperties.Jwt(
          Base64.getEncoder().encodeToString(new byte[32]),
          "tradepilot",
          Duration.ofMinutes(15),
          false);
  private final SecretKey key = JwtKeys.resolve(jwtSettings);

  private AuthService service(boolean signupEnabled) {
    SecurityProperties props =
        new SecurityProperties(
            jwtSettings,
            Duration.ofDays(14),
            signupEnabled,
            new SecurityProperties.Login(5, Duration.ofMinutes(15)));
    return new AuthService(
        users,
        tokens,
        encoder,
        new AccessTokenIssuer(new NimbusJwtEncoder(new ImmutableSecret<>(key)), props, clock),
        new LoginAttemptLimiter(props, clock),
        new TwoFactorService(
            new InMemoryStores.TwoFactor(),
            new SecretCipher(TwoFactorFixture.SETTINGS),
            users,
            encoder,
            TwoFactorFixture.SETTINGS,
            clock),
        new LoginChallenges(TwoFactorFixture.SETTINGS, clock),
        props,
        clock);
  }

  /** Unwraps a login that needed no authenticator code. */
  private static AuthTokens tokensOf(LoginResult result) {
    return ((LoginResult.SignedIn) result).tokens();
  }

  @Test
  void signupStoresNormalisedEmailAndHashedPassword() {
    AppUser user = service(true).signup("  Naveen@Example.COM ", PASSWORD);

    assertThat(user.email()).isEqualTo("naveen@example.com");
    assertThat(user.passwordHash()).startsWith("{bcrypt}").doesNotContain(PASSWORD);
    assertThat(users.findByEmail("naveen@example.com")).isPresent();
  }

  @Test
  void signupRefusedWhenDisabledTakenOrWeak() {
    assertReason(
        () -> service(false).signup("a@x.io", PASSWORD), AuthException.Reason.SIGNUP_DISABLED);
    AuthService service = service(true);
    service.signup("a@x.io", PASSWORD);
    assertReason(() -> service.signup("A@x.io", PASSWORD), AuthException.Reason.EMAIL_TAKEN);
    assertReason(() -> service.signup("b@x.io", "short"), AuthException.Reason.WEAK_PASSWORD);
    assertReason(
        () -> service.signup("b@x.io", "é".repeat(40)), AuthException.Reason.WEAK_PASSWORD);
  }

  @Test
  void loginIssuesAVerifiableAccessToken() {
    AuthService service = service(true);
    AppUser user = service.signup("a@x.io", PASSWORD);

    AuthTokens issued = tokensOf(service.login("A@X.io", PASSWORD));

    Jwt jwt = decoderAt(clock.instant()).decode(issued.accessToken());
    assertThat(jwt.getSubject()).isEqualTo(user.id().toString());
    assertThat(jwt.getClaimAsStringList(AccessTokenIssuer.ROLES_CLAIM)).containsExactly("USER");
    assertThat(jwt.getExpiresAt()).isEqualTo(clock.instant().plus(Duration.ofMinutes(15)));
    assertThat(issued.refreshToken()).hasSizeGreaterThan(40);
    assertThat(tokens.byId.values())
        .allSatisfy(t -> assertThat(t.tokenHash()).isNotEqualTo(issued.refreshToken()));
  }

  @Test
  void loginRefusesWrongPasswordUnknownEmailAndDisabledUserTheSameWay() {
    AuthService service = service(true);
    AppUser user = service.signup("a@x.io", PASSWORD);
    assertReason(
        () -> service.login("a@x.io", "wrong password!!"),
        AuthException.Reason.INVALID_CREDENTIALS);
    assertReason(
        () -> service.login("nobody@x.io", PASSWORD), AuthException.Reason.INVALID_CREDENTIALS);

    users.byId.put(
        user.id(),
        new AppUser(
            user.id(),
            user.email(),
            user.passwordHash(),
            user.role(),
            UserStatus.DISABLED,
            user.createdAt()));
    assertReason(() -> service.login("a@x.io", PASSWORD), AuthException.Reason.INVALID_CREDENTIALS);
  }

  @Test
  void loginLocksAfterRepeatedFailures() {
    AuthService service = service(true);
    service.signup("a@x.io", PASSWORD);
    for (int i = 0; i < 5; i++) {
      assertReason(
          () -> service.login("a@x.io", "wrong password!!"),
          AuthException.Reason.INVALID_CREDENTIALS);
    }
    // Even the right password is refused while locked.
    assertReason(() -> service.login("a@x.io", PASSWORD), AuthException.Reason.LOGIN_LOCKED);
  }

  @Test
  void refreshRotatesTheToken() {
    AuthService service = service(true);
    service.signup("a@x.io", PASSWORD);
    AuthTokens first = tokensOf(service.login("a@x.io", PASSWORD));

    AuthTokens second = service.refresh(first.refreshToken());

    assertThat(second.refreshToken()).isNotEqualTo(first.refreshToken());
    assertThat(service.refresh(second.refreshToken()).accessToken()).isNotBlank();
  }

  @Test
  void reusingAnOldRefreshTokenRevokesTheWholeSession() {
    AuthService service = service(true);
    service.signup("a@x.io", PASSWORD);
    AuthTokens first = tokensOf(service.login("a@x.io", PASSWORD));
    AuthTokens second = service.refresh(first.refreshToken());

    // An attacker replays the stolen first token...
    assertReason(
        () -> service.refresh(first.refreshToken()), AuthException.Reason.INVALID_REFRESH_TOKEN);
    // ...so the legitimate newer token is revoked too, and both must log in again.
    assertReason(
        () -> service.refresh(second.refreshToken()), AuthException.Reason.INVALID_REFRESH_TOKEN);
  }

  @Test
  void expiredUnknownAndLoggedOutTokensAreRefused() {
    AuthService service = service(true);
    service.signup("a@x.io", PASSWORD);
    assertReason(() -> service.refresh("never-issued"), AuthException.Reason.INVALID_REFRESH_TOKEN);

    AuthTokens loggedOut = tokensOf(service.login("a@x.io", PASSWORD));
    service.logout(loggedOut.refreshToken());
    assertReason(
        () -> service.refresh(loggedOut.refreshToken()),
        AuthException.Reason.INVALID_REFRESH_TOKEN);

    AuthTokens expiring = tokensOf(service.login("a@x.io", PASSWORD));
    clock.advance(Duration.ofDays(14));
    assertReason(
        () -> service.refresh(expiring.refreshToken()), AuthException.Reason.INVALID_REFRESH_TOKEN);
  }

  /** Decoder whose expiry check uses the test clock's time. */
  private NimbusJwtDecoder decoderAt(Instant now) {
    NimbusJwtDecoder decoder =
        NimbusJwtDecoder.withSecretKey(key).macAlgorithm(MacAlgorithm.HS256).build();
    JwtTimestampValidator timestamps = new JwtTimestampValidator();
    timestamps.setClock(Clock.fixed(now, ZoneOffset.UTC));
    decoder.setJwtValidator(
        new DelegatingOAuth2TokenValidator<>(new JwtIssuerValidator("tradepilot"), timestamps));
    return decoder;
  }

  private static void assertReason(
      org.assertj.core.api.ThrowableAssert.ThrowingCallable call, AuthException.Reason reason) {
    assertThatThrownBy(call)
        .isInstanceOfSatisfying(AuthException.class, e -> assertThat(e.reason()).isEqualTo(reason));
  }
}
