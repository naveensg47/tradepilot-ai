package ai.tradepilot.user.auth;

import ai.tradepilot.user.AppUser;
import ai.tradepilot.user.UserRepository;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.OptionalLong;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Two-step sign-in with an authenticator app (ADR-0054): setting it up, switching it on and off,
 * and checking a code during sign-in.
 *
 * <p>Setup is two steps on purpose. The secret is shown first (as a QR code in the app) but sign-in
 * only starts asking for codes once the trader has typed one correct code back. That proves the
 * phone really holds the secret, so nobody locks themselves out by scanning half a QR code.
 *
 * <p>Switching it on also hands out one-time recovery codes, shown once. They are stored as SHA-256
 * hashes, which also means they keep working if the encryption key is ever lost.
 */
@Service
public class TwoFactorService {

  private static final Logger log = LoggerFactory.getLogger(TwoFactorService.class);

  /** 160 bits: the secret size RFC 4226 recommends for HMAC-SHA1. */
  static final int SECRET_BYTES = 20;

  /** Recovery code alphabet without look-alikes (no i, l, o, 0, 1). */
  private static final String RECOVERY_ALPHABET = "abcdefghjkmnpqrstuvwxyz23456789";

  private static final int RECOVERY_HALF = 4;
  private static final SecureRandom RANDOM = new SecureRandom();

  private final TwoFactorRepository repository;
  private final SecretCipher cipher;
  private final UserRepository users;
  private final PasswordEncoder passwordEncoder;
  private final TwoFactorProperties settings;
  private final Clock clock;

  /**
   * @param repository secret and recovery code storage
   * @param cipher encrypts secrets at rest
   * @param users account storage, to check the password before switching it off
   * @param passwordEncoder checks that password
   * @param settings two-step sign-in settings
   * @param clock time source
   */
  public TwoFactorService(
      TwoFactorRepository repository,
      SecretCipher cipher,
      UserRepository users,
      PasswordEncoder passwordEncoder,
      TwoFactorProperties settings,
      Clock clock) {
    this.repository = repository;
    this.cipher = cipher;
    this.users = users;
    this.passwordEncoder = passwordEncoder;
    this.settings = settings;
    this.clock = clock;
  }

  /**
   * What the Security settings page shows.
   *
   * @param available whether the server has an encryption key, so it can be switched on
   * @param enabled whether sign-in asks for a code
   * @param recoveryCodesLeft unused recovery codes
   */
  public record Status(boolean available, boolean enabled, int recoveryCodesLeft) {}

  /**
   * What the app needs to add the account: the secret typed by hand, or the link in a QR code.
   *
   * @param secret Base32 secret, for typing into the app by hand
   * @param otpauthUri {@code otpauth://} link the QR code encodes
   */
  public record Setup(String secret, String otpauthUri) {}

  /**
   * Returns the current state for an account.
   *
   * @param userId account id
   * @return availability, on/off and recovery codes left
   */
  public Status status(UUID userId) {
    boolean enabled = isEnabled(userId);
    return new Status(
        cipher.available(), enabled, enabled ? repository.recoveryCodesLeft(userId) : 0);
  }

  /**
   * Returns whether sign-in for this account asks for a code.
   *
   * @param userId account id
   * @return true when switched on
   */
  public boolean isEnabled(UUID userId) {
    return repository.find(userId).map(TwoFactorSecret::enabled).orElse(false);
  }

  /**
   * Starts setup: creates a new secret, replacing an unfinished one.
   *
   * @param userId account id
   * @param email shown in the authenticator app as the account name
   * @return the secret and the QR code link
   * @throws AuthException when the server has no key or it is already on
   */
  @Transactional
  public Setup beginSetup(UUID userId, String email) {
    requireAvailable();
    byte[] secret = new byte[SECRET_BYTES];
    RANDOM.nextBytes(secret);
    if (!repository.savePending(userId, cipher.encrypt(secret), clock.instant())) {
      throw alreadyOn();
    }
    String base32 = TotpCodes.base32(secret);
    log.info("User {} started two-step sign-in setup", userId);
    return new Setup(base32, otpauthUri(email, base32));
  }

  /**
   * Finishes setup with the first code from the app and switches it on.
   *
   * @param userId account id
   * @param code six-digit code from the app
   * @return the recovery codes, shown once and never again
   * @throws AuthException when setup was not started, it is already on, or the code is wrong
   */
  @Transactional
  public List<String> enable(UUID userId, String code) {
    requireAvailable();
    TwoFactorSecret row =
        repository
            .find(userId)
            .orElseThrow(() ->
                new AuthException(AuthException.Reason.TWO_FACTOR_STATE, "Start the setup first."));
    if (row.enabled()) {
      throw alreadyOn();
    }
    OptionalLong step = TotpCodes.match(cipher.decrypt(row.secretCipher()), code, clock.instant());
    if (step.isEmpty()) {
      log.info("User {} typed a wrong code while setting up two-step sign-in", userId);
      throw wrongCode();
    }
    List<String> codes = new ArrayList<>();
    List<String> hashes = new ArrayList<>();
    for (int i = 0; i < settings.recoveryCodes(); i++) {
      String recovery = newRecoveryCode();
      codes.add(recovery);
      hashes.add(OpaqueTokens.sha256(recovery));
    }
    if (!repository.enable(userId, step.getAsLong(), hashes, clock.instant())) {
      throw alreadyOn();
    }
    log.info("User {} switched two-step sign-in on", userId);
    return codes;
  }

  /**
   * Switches it off. Needs both the password and a current code (or a recovery code), so neither a
   * stolen session nor a stolen phone alone can remove the protection.
   *
   * @param userId account id
   * @param password the account password
   * @param code current code or a recovery code
   * @throws AuthException when it is off, or the password or code is wrong
   */
  @Transactional
  public void disable(UUID userId, String password, String code) {
    AppUser user =
        users
            .findById(userId)
            .orElseThrow(() ->
                new AuthException(
                    AuthException.Reason.INVALID_CREDENTIALS, "Invalid email or password."));
    if (!isEnabled(userId)) {
      throw new AuthException(
          AuthException.Reason.TWO_FACTOR_STATE, "Two-step sign-in is already off.");
    }
    if (password == null || !passwordEncoder.matches(password, user.passwordHash())) {
      log.info("User {} typed a wrong password while switching two-step sign-in off", userId);
      throw new AuthException(AuthException.Reason.WRONG_PASSWORD, "Wrong password.");
    }
    if (!verify(userId, code)) {
      throw wrongCode();
    }
    repository.delete(userId);
    log.warn("User {} switched two-step sign-in off", userId);
  }

  /**
   * Checks a code during sign-in: a six-digit app code (each one usable once) or a recovery code
   * (used up when it works).
   *
   * @param userId account id
   * @param typed code as typed
   * @return true when the code is right and was not used before
   */
  @Transactional
  public boolean verify(UUID userId, String typed) {
    TwoFactorSecret row = repository.find(userId).filter(TwoFactorSecret::enabled).orElse(null);
    if (row == null || typed == null) {
      return false;
    }
    String compact = typed.replace(" ", "").replace("-", "").toLowerCase(Locale.ROOT);
    if (compact.length() == TotpCodes.DIGITS && compact.chars().allMatch(Character::isDigit)) {
      OptionalLong step =
          TotpCodes.match(cipher.decrypt(row.secretCipher()), compact, clock.instant());
      if (step.isEmpty()) {
        return false;
      }
      if (step.getAsLong() <= row.lastUsedStep()
          || !repository.markStepUsed(userId, step.getAsLong())) {
        log.warn("User {} sent an app code that was already used", userId);
        return false;
      }
      return true;
    }
    if (compact.length() == RECOVERY_HALF * 2) {
      String formatted =
          compact.substring(0, RECOVERY_HALF) + "-" + compact.substring(RECOVERY_HALF);
      if (repository.useRecoveryCode(userId, OpaqueTokens.sha256(formatted), clock.instant())) {
        log.warn(
            "User {} signed in with a recovery code; {} left",
            userId,
            repository.recoveryCodesLeft(userId));
        return true;
      }
    }
    return false;
  }

  /** Builds the link an authenticator app reads from the QR code (Key Uri Format). */
  private String otpauthUri(String email, String base32) {
    String issuer = settings.issuer();
    String label = encode(issuer + ":" + email);
    return "otpauth://totp/%s?secret=%s&issuer=%s&algorithm=SHA1&digits=%d&period=%d"
        .formatted(label, base32, encode(issuer), TotpCodes.DIGITS, TotpCodes.PERIOD_SECONDS);
  }

  /** Percent-encodes for a URI path or query, with spaces as %20 as authenticator apps expect. */
  private static String encode(String text) {
    return URLEncoder.encode(text, StandardCharsets.UTF_8).replace("+", "%20");
  }

  /** Creates one recovery code such as {@code k7pm-x3dq}. */
  private static String newRecoveryCode() {
    StringBuilder out = new StringBuilder(RECOVERY_HALF * 2 + 1);
    for (int i = 0; i < RECOVERY_HALF * 2; i++) {
      if (i == RECOVERY_HALF) {
        out.append('-');
      }
      out.append(RECOVERY_ALPHABET.charAt(RANDOM.nextInt(RECOVERY_ALPHABET.length())));
    }
    return out.toString();
  }

  /** Refuses when the server has no encryption key. */
  private void requireAvailable() {
    if (!cipher.available()) {
      throw new AuthException(
          AuthException.Reason.TWO_FACTOR_UNAVAILABLE,
          "Two-step sign-in needs TRADEPILOT_ENCRYPTION_KEY on the server (docs/setup/credentials.md).");
    }
  }

  /** The error for a code that is wrong or already used. */
  private static AuthException wrongCode() {
    return new AuthException(
        AuthException.Reason.INVALID_CODE, "That code is not right. Try the newest one.");
  }

  /** The error for setting it up when it is already on. */
  private static AuthException alreadyOn() {
    return new AuthException(
        AuthException.Reason.TWO_FACTOR_STATE, "Two-step sign-in is already on.");
  }
}
