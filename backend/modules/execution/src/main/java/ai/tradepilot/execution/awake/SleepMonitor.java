package ai.tradepilot.execution.awake;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.function.LongSupplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Notices, after waking, that the computer slept (ADR-0133).
 *
 * <p>Two clocks tell sleep apart from a busy or paused app: the wall clock runs on during sleep,
 * while {@link System#nanoTime()} stops with the processor on macOS and Linux. The difference
 * between two beats is the time asleep. A long garbage collection or a debugger breakpoint moves
 * both clocks alike and is not reported as sleep.
 *
 * <p>Kept in memory: a restart forgets it.
 */
@Component
public class SleepMonitor {

  private static final Logger log = LoggerFactory.getLogger(SleepMonitor.class);

  private final KeepAwakeSettings settings;
  private final Clock clock;
  private final LongSupplier awakeNanos;

  private Instant lastWall;
  private long lastAwake;
  private ComputerSleep unreported;
  private ComputerSleep last;

  /**
   * @param settings shortest sleep that counts, and when one is over
   * @param clock wall clock
   */
  @Autowired
  public SleepMonitor(KeepAwakeSettings settings, Clock clock) {
    this(settings, clock, System::nanoTime);
  }

  /**
   * @param settings shortest sleep that counts, and when one is over
   * @param clock wall clock
   * @param awakeNanos a clock that stops while the computer sleeps
   */
  SleepMonitor(KeepAwakeSettings settings, Clock clock, LongSupplier awakeNanos) {
    this.settings = settings;
    this.clock = clock;
    this.awakeNanos = awakeNanos;
    this.lastWall = clock.instant();
    this.lastAwake = awakeNanos.getAsLong();
  }

  /** Compares the two clocks since the last beat. */
  @Scheduled(fixedDelayString = "${tradepilot.keep-awake.beat-every:5s}")
  public synchronized void beat() {
    Instant wall = clock.instant();
    long awake = awakeNanos.getAsLong();
    Duration asleep = Duration.between(lastWall, wall).minusNanos(awake - lastAwake);
    if (asleep.compareTo(settings.minSleep()) >= 0) {
      ComputerSleep sleep = new ComputerSleep(lastWall, wall, asleep);
      unreported = unreported == null ? sleep : unreported.and(sleep);
      last = continues(sleep) ? last.and(sleep) : sleep;
      log.warn("This computer slept for {} s; the autopilot was stopped", asleep.toSeconds());
    }
    lastWall = wall;
    lastAwake = awake;
  }

  /**
   * The sleep to tell the trader about, once the computer has stayed awake for a while. Sleeps that
   * were never marked reported are joined into one.
   *
   * @return the sleep, or empty when there is none or it may not be over
   */
  public synchronized Optional<ComputerSleep> toReport() {
    return Optional.ofNullable(unreported)
        .filter(s -> !clock.instant().isBefore(s.to().plus(settings.settleFor())));
  }

  /**
   * Marks a sleep as told, or not worth telling. A sleep that started since stays to be reported.
   *
   * @param told the sleep from {@link #toReport()}
   */
  public synchronized void reported(ComputerSleep told) {
    if (told.equals(unreported)) {
      unreported = null;
    }
  }

  /**
   * The latest sleep. Looks at the clocks first, so a caller that runs right after waking, before
   * the next beat, already knows about it.
   *
   * @return the latest sleep since the app started, if any
   */
  public synchronized Optional<ComputerSleep> lastSleep() {
    beat();
    return Optional.ofNullable(last);
  }

  /** Whether a sleep follows the last one after only a short wake-up. */
  private boolean continues(ComputerSleep sleep) {
    return last != null && sleep.from().isBefore(last.to().plus(settings.settleFor()));
  }
}
