package ai.tradepilot.user.auth;

import java.time.Clock;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * The short-lived "password was right, now type your code" step of a two-step sign-in.
 *
 * <p>After a correct password the client gets a random challenge instead of tokens. It must send
 * that challenge back with a code within {@code challengeTtl}. Only the SHA-256 of the challenge is
 * kept, and only in memory: a restart simply asks for the password again, which is harmless. After
 * {@code maxCodeAttempts} wrong codes the challenge is thrown away, so a stolen password cannot be
 * paired with endless code guesses.
 */
@Component
public class LoginChallenges {

  private static final Logger log = LoggerFactory.getLogger(LoginChallenges.class);

  private final TwoFactorProperties settings;
  private final Clock clock;
  private final Map<String, Pending> pending = new ConcurrentHashMap<>();

  /**
   * @param settings two-step sign-in settings (lifetime and attempt limit)
   * @param clock time source
   */
  public LoginChallenges(TwoFactorProperties settings, Clock clock) {
    this.settings = settings;
    this.clock = clock;
  }

  /**
   * An open challenge.
   *
   * @param userId account that typed the right password
   * @param email normalised email, for the login attempt limiter
   * @param expiresAt when it stops working
   * @param wrongCodes wrong codes typed so far
   */
  record Pending(UUID userId, String email, Instant expiresAt, int wrongCodes) {}

  /**
   * An issued challenge, as handed to the client.
   *
   * @param value random challenge value
   * @param expiresAt when it stops working
   */
  record Issued(String value, Instant expiresAt) {}

  /**
   * Opens a challenge for an account whose password was right.
   *
   * @param userId account id
   * @param email normalised email
   * @return the challenge to send to the client
   */
  Issued open(UUID userId, String email) {
    Instant now = clock.instant();
    pending.values().removeIf(p -> !p.expiresAt().isAfter(now));
    String value = OpaqueTokens.generate();
    Instant expiresAt = now.plus(settings.challengeTtl());
    pending.put(OpaqueTokens.sha256(value), new Pending(userId, email, expiresAt, 0));
    log.debug("Opened a sign-in code step for user {}", userId);
    return new Issued(value, expiresAt);
  }

  /**
   * Looks up an open challenge.
   *
   * @param value challenge as sent by the client
   * @return the challenge, or empty when unknown, used up or expired
   */
  Optional<Pending> find(String value) {
    if (value == null) {
      return Optional.empty();
    }
    String key = OpaqueTokens.sha256(value);
    Pending found = pending.get(key);
    if (found == null) {
      return Optional.empty();
    }
    if (!found.expiresAt().isAfter(clock.instant())) {
      pending.remove(key);
      return Optional.empty();
    }
    return Optional.of(found);
  }

  /**
   * Counts a wrong code; the challenge is dropped once the limit is reached.
   *
   * @param value challenge as sent by the client
   * @return true when the challenge is still open for another try
   */
  boolean recordWrongCode(String value) {
    Pending after =
        pending.computeIfPresent(
            OpaqueTokens.sha256(value),
            (k, p) ->
                p.wrongCodes() + 1 >= settings.maxCodeAttempts()
                    ? null
                    : new Pending(p.userId(), p.email(), p.expiresAt(), p.wrongCodes() + 1));
    if (after == null) {
      log.info("Sign-in code step closed after too many wrong codes");
    }
    return after != null;
  }

  /**
   * Closes a challenge after a right code, so it cannot be used again.
   *
   * @param value challenge as sent by the client
   */
  void close(String value) {
    pending.remove(OpaqueTokens.sha256(value));
  }
}
