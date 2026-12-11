package ai.tradepilot.signal.pipeline;

import java.time.Clock;
import java.util.concurrent.atomic.AtomicReference;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * The weekend pause switch (ADR-0048): on by default, changed by the trader in Settings, kept in
 * the database and cached in memory so every candle close can check it without a query.
 */
@Service
public class WeekendPause {

  private static final Logger log = LoggerFactory.getLogger(WeekendPause.class);

  private final WeekendPauseSettings settings;
  private final WeekendPauseRepository repository;
  private final Clock clock;
  private final AtomicReference<Boolean> cached = new AtomicReference<>();

  /**
   * @param settings default and window
   * @param repository the stored switch
   * @param clock time source
   */
  public WeekendPause(
      WeekendPauseSettings settings, WeekendPauseRepository repository, Clock clock) {
    this.settings = settings;
    this.repository = repository;
    this.clock = clock;
  }

  /**
   * Whether new trades pause at the weekend. A database error falls back to the configured default.
   *
   * @return {@code true} when on
   */
  public boolean isOn() {
    Boolean value = cached.get();
    if (value != null) {
      return value;
    }
    try {
      value = repository.find().orElse(settings.enabled());
      cached.set(value);
      return value;
    } catch (RuntimeException e) {
      log.warn(
          "Weekend pause switch unreadable, using the default ({}): {}",
          settings.enabled(),
          e.getMessage());
      return settings.enabled();
    }
  }

  /**
   * Switches the pause on or off.
   *
   * @param enabled on or off
   * @return the new value
   */
  public boolean set(boolean enabled) {
    repository.save(enabled, clock.instant());
    cached.set(enabled);
    log.info("Weekend pause switched {} by the trader", enabled ? "ON" : "OFF");
    return enabled;
  }

  /**
   * The weekend window.
   *
   * @return when the pause runs
   */
  public MarketHoursSettings.WeeklyClosure window() {
    return settings.window();
  }
}
