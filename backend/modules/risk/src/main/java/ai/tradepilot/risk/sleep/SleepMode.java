package ai.tradepilot.risk.sleep;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalTime;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Answers "is this account in sleep mode, and until when?" and changes the set-up (ADR-0052).
 *
 * <p>An account is asleep while the schedule says so, while an "I'm away until" has not passed, or
 * until the end that was fixed when the current sleep started. That fixed end ({@code
 * committed_until}) is what makes sleep mode impossible to end early: switching the schedule off,
 * moving its end earlier or clearing "away until" changes the next sleep, not the one running.
 * Making it longer, or starting it, takes effect at once.
 */
@Service
public class SleepMode {

  private static final Logger log = LoggerFactory.getLogger(SleepMode.class);

  private final SleepModeRepository repository;
  private final SleepProperties properties;
  private final Clock clock;

  /**
   * @param repository stored set-ups
   * @param properties zone, defaults and limits
   * @param clock time source
   */
  public SleepMode(SleepModeRepository repository, SleepProperties properties, Clock clock) {
    this.repository = repository;
    this.properties = properties;
    this.clock = clock;
  }

  /**
   * The account's sleep status now. When a sleep is running, its end is stored, so it survives a
   * restart and cannot be shortened.
   *
   * @param userId account owner
   * @return the status
   */
  public SleepStatus status(UUID userId) {
    Instant now = clock.instant();
    SleepSettings s = settings(userId);
    Instant next = s.nextStart(now, properties.zone()).orElse(null);
    Optional<Instant> until =
        Stream.of(
                s.scheduledEnd(now, properties.zone()).orElse(null),
                s.awayUntil(),
                s.committedUntil())
            .filter(Objects::nonNull)
            .filter(now::isBefore)
            .max(Instant::compareTo);
    if (until.isEmpty()) {
      return SleepStatus.awake(s, next);
    }
    if (s.committedUntil() == null || until.get().isAfter(s.committedUntil())) {
      repository.commit(userId, until.get(), now);
      log.info("Sleep mode on for user {} until {}", userId, until.get());
    }
    return new SleepStatus(true, until.get(), s, next);
  }

  /**
   * Whether the account is in sleep mode now.
   *
   * @param userId account owner
   * @return {@code true} while the safer limits apply
   */
  public boolean asleep(UUID userId) {
    return status(userId).asleep();
  }

  /**
   * Sets the daily schedule. Switching it on during its hours starts sleep at once; switching it
   * off or shortening it does not end a sleep that is running.
   *
   * @param userId account owner
   * @param enabled whether the schedule is on
   * @param start daily start, local time
   * @param end daily end, local time
   * @return the status after the change
   * @throws IllegalArgumentException when start and end are the same time
   */
  public SleepStatus setSchedule(UUID userId, boolean enabled, LocalTime start, LocalTime end) {
    SleepSettings old = settings(userId);
    SleepSettings changed =
        new SleepSettings(enabled, start, end, old.awayUntil(), old.committedUntil());
    repository.save(userId, changed, clock.instant());
    log.info("User {} set the sleep schedule {} {}-{}", userId, enabled ? "on" : "off", start, end);
    return status(userId);
  }

  /**
   * "I'm away until": sleep mode from now until then. A later time lengthens a running sleep; an
   * earlier one, or {@code null}, only clears it for next time.
   *
   * @param userId account owner
   * @param until when the trader is back, or {@code null} to clear
   * @return the status after the change
   * @throws IllegalArgumentException when the time is not in the future or too far away
   */
  public SleepStatus awayUntil(UUID userId, Instant until) {
    Instant now = clock.instant();
    if (until != null) {
      if (!until.isAfter(now)) {
        throw new IllegalArgumentException("Pick a time in the future.");
      }
      if (until.isAfter(now.plus(properties.maxAway()))) {
        throw new IllegalArgumentException(
            "Pick a time within %d days.".formatted(properties.maxAway().toDays()));
      }
    }
    SleepSettings old = settings(userId);
    repository.save(
        userId,
        new SleepSettings(
            old.scheduleEnabled(), old.start(), old.end(), until, old.committedUntil()),
        now);
    log.info("User {} is away until {}", userId, until == null ? "(cleared)" : until);
    return status(userId);
  }

  /** The stored set-up, or the defaults (schedule off) for an account that never set one. */
  private SleepSettings settings(UUID userId) {
    return repository
        .find(userId)
        .orElseGet(() ->
            new SleepSettings(
                false, properties.defaultStart(), properties.defaultEnd(), null, null));
  }
}
