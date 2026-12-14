package ai.tradepilot.user.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import ai.tradepilot.user.AppUser;
import com.nimbusds.jose.jwk.source.ImmutableSecret;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

/**
 * Two-step sign-in end to end through {@link AuthService} and {@link TwoFactorService}: setup,
 * confirming the first code, signing in with a code or a recovery code, replay and guess limits,
 * and switching it off. Real crypto, in-memory storage.
 */
class TwoFactorServiceTest {

  private static final String PASSWORD = "correct horse battery";
  private static final String EMAIL = "a@x.io";

  private final MutableClock clock = new MutableClock(Instant.parse("2026-12-14T03:00:10Z"));
  private final InMemoryStores.Users users = new InMemoryStores.Users();
  private final InMemoryStores.TwoFactor store = new InMemoryStores.TwoFactor();
  private final PasswordEncoder encoder =
      PasswordEncoderFactories.createDelegatingPasswordEncoder();
  private final SecurityProperties props =
      new SecurityProperties(
          new SecurityProperties.Jwt(
              Base64.getEncoder().encodeToString(new byte[32]),
              "tradepilot",
              Duration.ofMinutes(15),
              false),
          Duration.ofDays(14),
          true,
          new SecurityProperties.Login(5, Duration.ofMinutes(15)));
  private final TwoFactorService twoFactor =
      new TwoFactorService(
          store,
          new SecretCipher(TwoFactorFixture.SETTINGS),
          users,
          encoder,
          TwoFactorFixture.SETTINGS,
          clock);
  private final AuthService auth =
      new AuthService(
          users,
          new InMemoryStores.Tokens(),
          encoder,
          new AccessTokenIssuer(
              new NimbusJwtEncoder(new ImmutableSecret<>(JwtKeys.resolve(props.jwt()))),
              props,
              clock),
          new LoginAttemptLimiter(props, clock),
          twoFactor,
          new LoginChallenges(TwoFactorFixture.SETTINGS, clock),
          props,
          clock);

  private final AppUser user = auth.signup(EMAIL, PASSWORD);

  @Test
  void setupOnlyTakesEffectAfterTheFirstRightCode() {
    TwoFactorService.Setup setup = twoFactor.beginSetup(user.id(), EMAIL);

    assertThat(setup.otpauthUri())
        .startsWith("otpauth://totp/TradePilot%3Aa%40x.io?secret=" + setup.secret())
        .contains("issuer=TradePilot", "digits=6", "period=30");
    assertThat(auth.login(EMAIL, PASSWORD)).isInstanceOf(LoginResult.SignedIn.class);
    assertReason(() -> twoFactor.enable(user.id(), "000000"), AuthException.Reason.INVALID_CODE);

    List<String> recovery = twoFactor.enable(user.id(), codeNow(setup));

    assertThat(recovery).hasSize(4).allMatch(c -> c.matches("[a-z2-9]{4}-[a-z2-9]{4}"));
    assertThat(twoFactor.status(user.id())).isEqualTo(new TwoFactorService.Status(true, true, 4));
    assertReason(
        () -> twoFactor.beginSetup(user.id(), EMAIL), AuthException.Reason.TWO_FACTOR_STATE);
  }

  @Test
  void signInNeedsTheCodeAndEachCodeWorksOnce() {
    TwoFactorService.Setup setup = switchedOn();
    clock.advance(Duration.ofSeconds(30));

    LoginResult.CodeNeeded first = (LoginResult.CodeNeeded) auth.login(EMAIL, PASSWORD);
    String code = codeNow(setup);
    AuthTokens tokens = auth.completeLogin(first.challenge(), code);

    assertThat(tokens.accessToken()).isNotBlank();
    assertReason(
        () -> auth.completeLogin(first.challenge(), code), AuthException.Reason.INVALID_CHALLENGE);
    LoginResult.CodeNeeded second = (LoginResult.CodeNeeded) auth.login(EMAIL, PASSWORD);
    assertReason(
        () -> auth.completeLogin(second.challenge(), code), AuthException.Reason.INVALID_CODE);
  }

  @Test
  void wrongCodesCloseTheChallengeAndExpiryEndsIt() {
    switchedOn();
    LoginResult.CodeNeeded challenge = (LoginResult.CodeNeeded) auth.login(EMAIL, PASSWORD);

    assertReason(
        () -> auth.completeLogin(challenge.challenge(), "000000"),
        AuthException.Reason.INVALID_CODE);
    assertReason(
        () -> auth.completeLogin(challenge.challenge(), "000001"),
        AuthException.Reason.INVALID_CODE);
    assertReason(
        () -> auth.completeLogin(challenge.challenge(), "000002"),
        AuthException.Reason.INVALID_CHALLENGE);

    LoginResult.CodeNeeded late = (LoginResult.CodeNeeded) auth.login(EMAIL, PASSWORD);
    clock.advance(Duration.ofMinutes(6));
    assertReason(
        () -> auth.completeLogin(late.challenge(), "123456"),
        AuthException.Reason.INVALID_CHALLENGE);
  }

  @Test
  void aRecoveryCodeWorksOnceInAnyFormat() {
    switchedOn();
    String recovery = lastRecovery.get(0);

    LoginResult.CodeNeeded first = (LoginResult.CodeNeeded) auth.login(EMAIL, PASSWORD);
    assertThat(auth.completeLogin(first.challenge(), " " + recovery.toUpperCase() + " "))
        .isNotNull();
    assertThat(twoFactor.status(user.id()).recoveryCodesLeft()).isEqualTo(3);

    LoginResult.CodeNeeded second = (LoginResult.CodeNeeded) auth.login(EMAIL, PASSWORD);
    assertReason(
        () -> auth.completeLogin(second.challenge(), recovery.replace("-", "")),
        AuthException.Reason.INVALID_CODE);
  }

  @Test
  void switchingOffNeedsPasswordAndCode() {
    TwoFactorService.Setup setup = switchedOn();
    clock.advance(Duration.ofSeconds(30));

    assertReason(
        () -> twoFactor.disable(user.id(), "wrong password!!", codeNow(setup)),
        AuthException.Reason.INVALID_CREDENTIALS);
    assertReason(
        () -> twoFactor.disable(user.id(), PASSWORD, "000000"), AuthException.Reason.INVALID_CODE);

    twoFactor.disable(user.id(), PASSWORD, codeNow(setup));

    assertThat(twoFactor.isEnabled(user.id())).isFalse();
    assertThat(auth.login(EMAIL, PASSWORD)).isInstanceOf(LoginResult.SignedIn.class);
  }

  @Test
  void withoutAKeyItCannotBeSwitchedOn() {
    TwoFactorProperties noKey =
        new TwoFactorProperties("", "TradePilot", Duration.ofMinutes(5), 3, 4);
    TwoFactorService off =
        new TwoFactorService(store, new SecretCipher(noKey), users, encoder, noKey, clock);

    assertThat(off.status(user.id()).available()).isFalse();
    assertReason(
        () -> off.beginSetup(user.id(), EMAIL), AuthException.Reason.TWO_FACTOR_UNAVAILABLE);
  }

  /** Recovery codes from the last {@link #switchedOn()}. */
  private List<String> lastRecovery = List.of();

  /** Sets up and confirms two-step sign-in; returns the setup so tests can make codes. */
  private TwoFactorService.Setup switchedOn() {
    TwoFactorService.Setup setup = twoFactor.beginSetup(user.id(), EMAIL);
    lastRecovery = twoFactor.enable(user.id(), codeNow(setup));
    return setup;
  }

  /** What the phone would show right now. */
  private String codeNow(TwoFactorService.Setup setup) {
    return TotpCodes.codeAt(TotpCodes.fromBase32(setup.secret()), TotpCodes.step(clock.instant()));
  }

  private static void assertReason(ThrowingCallable call, AuthException.Reason reason) {
    assertThatThrownBy(call)
        .isInstanceOfSatisfying(AuthException.class, e -> assertThat(e.reason()).isEqualTo(reason));
  }
}
