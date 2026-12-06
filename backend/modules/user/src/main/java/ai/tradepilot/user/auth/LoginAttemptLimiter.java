package ai.tradepilot.user.auth;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Brute-force protection: after {@code maxFailures} failed logins for one email within the lockout
 * window, further attempts are refused until the window passes (TDD 10.1 "rate-limited login").
 *
 * <p>State is in memory, which is enough for one backend instance. With several instances this
 * moves to Redis so all instances share the counters (noted in ADR-0009).
 */
@Component
public class LoginAttemptLimiter {

  private static final Logger log = LoggerFactory.getLogger(LoginAttemptLimiter.class);

  /** Above this many tracked emails, expired entries are purged so memory stays bounded. */
  static final int PURGE_THRESHOLD = 10_000;

  private final int maxFailures;
  private final Duration lockout;
  private final Clock clock;
  private final Map<String, Attempts> attempts = new ConcurrentHashMap<>();

  /**
   * @param properties security settings (failure limit and lockout duration)
   * @param clock time source
   */
  public LoginAttemptLimiter(SecurityProperties properties, Clock clock) {
    SecurityProperties.Login settings = properties.login();
    if (settings.maxFailures() < 1) {
      throw new IllegalArgumentException("maxFailures must be >= 1");
    }
    this.maxFailures = settings.maxFailures();
    this.lockout = settings.lockout();
    this.clock = clock;
  }

  /**
   * Refuses the attempt when the email is currently locked.
   *
   * @param email normalised email
   * @throws AuthException with {@link AuthException.Reason#LOGIN_LOCKED}
   */
  public void checkAllowed(String email) {
    Attempts current = attempts.get(email);
    Instant now = clock.instant();
    if (current != null && current.lockedUntil() != null && now.isBefore(current.lockedUntil())) {
      Duration retryAfter = Duration.between(now, current.lockedUntil());
      throw new AuthException(
          AuthException.Reason.LOGIN_LOCKED,
          "Too many failed logins. Try again later.",
          retryAfter);
    }
  }

  /**
   * Counts a failed attempt and locks the email once the limit is reached.
   *
   * @param email normalised email
   */
  public void recordFailure(String email) {
    Instant now = clock.instant();
    Attempts updated =
        attempts.compute(
            email,
            (key, old) -> {
              boolean windowOver = old == null || !now.isBefore(old.windowStart().plus(lockout));
              int failures = windowOver ? 1 : old.failures() + 1;
              Instant windowStart = windowOver ? now : old.windowStart();
              Instant lockedUntil = failures >= maxFailures ? now.plus(lockout) : null;
              return new Attempts(failures, windowStart, lockedUntil);
            });
    if (updated.lockedUntil() != null && updated.failures() == maxFailures) {
      log.warn(
          "Login locked for {} until {} after {} failures",
          email,
          updated.lockedUntil(),
          maxFailures);
    }
    if (attempts.size() > PURGE_THRESHOLD) {
      purgeExpired(now);
    }
  }

  /**
   * Clears the counter after a successful login.
   *
   * @param email normalised email
   */
  public void recordSuccess(String email) {
    attempts.remove(email);
  }

  /** Drops entries whose window and lock have both passed. */
  private void purgeExpired(Instant now) {
    attempts
        .entrySet()
        .removeIf(e -> {
          Attempts a = e.getValue();
          Instant end = a.lockedUntil() != null ? a.lockedUntil() : a.windowStart().plus(lockout);
          return !now.isBefore(end);
        });
    log.debug("Purged login attempt counters, {} remain", attempts.size());
  }

  /** Failure count for one email within the current window. */
  private record Attempts(int failures, Instant windowStart, Instant lockedUntil) {}
}
