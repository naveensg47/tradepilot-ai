package ai.tradepilot.notification.command;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.util.Base64;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;

/**
 * The one-time codes behind the "Yes, close everything" button. Each {@code /panic} gets a fresh
 * random code that works once and only for {@code tradepilot.alerts.commands.confirm-for} (60 s).
 * The codes live in memory only, so after a restart every old button has expired, and an old press
 * that Telegram delivers again can never close anything.
 */
@Component
public class PanicConfirmations {

  private static final int CODE_BYTES = 9;

  private final Map<String, Instant> expiries = new ConcurrentHashMap<>();
  private final SecureRandom random = new SecureRandom();
  private final CommandSettings settings;
  private final Clock clock;

  /**
   * @param settings how long a code works
   * @param clock time source
   */
  public PanicConfirmations(CommandSettings settings, Clock clock) {
    this.settings = settings;
    this.clock = clock;
  }

  /**
   * Creates a new code.
   *
   * @return a 12-character URL-safe code
   */
  public String issue() {
    Instant now = clock.instant();
    forgetExpired(now);
    byte[] bytes = new byte[CODE_BYTES];
    random.nextBytes(bytes);
    String code = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    expiries.put(code, now.plus(settings.confirmFor()));
    return code;
  }

  /**
   * Uses a code. A code works once: using it removes it, whether or not it was still valid.
   *
   * @param code the code from the button
   * @return {@code true} when the code was issued here and has not expired
   */
  public boolean use(String code) {
    Instant expiry = expiries.remove(code);
    return expiry != null && clock.instant().isBefore(expiry);
  }

  /** Drops codes that can no longer be used, so the map never grows. */
  private void forgetExpired(Instant now) {
    expiries.values().removeIf(expiry -> !now.isBefore(expiry));
  }
}
