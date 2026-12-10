package ai.tradepilot.signal.pipeline;

import ai.tradepilot.signal.pipeline.MarketHoursSettings.WeeklyClosure;
import java.time.Instant;
import java.time.ZonedDateTime;
import java.util.Optional;
import org.springframework.stereotype.Component;

/**
 * Tells whether an instrument's underlying market is closed at a moment (ADR-0029, "gold weekend
 * pause"). Pure logic on the configured weekly closures.
 */
@Component
public class MarketHours {

  private static final int MINUTES_PER_WEEK = 7 * 24 * 60;

  private final MarketHoursSettings settings;

  /**
   * @param settings weekly closures
   */
  public MarketHours(MarketHoursSettings settings) {
    this.settings = settings;
  }

  /**
   * Returns why the market is closed at {@code at}, or empty when it is open.
   *
   * @param symbol instrument symbol
   * @param at the moment (a candle close)
   * @return a plain reason, or empty
   */
  public Optional<String> closedReason(String symbol, Instant at) {
    WeeklyClosure c = settings.weekly().get(symbol);
    if (c == null) {
      return Optional.empty();
    }
    ZonedDateTime local = at.atZone(c.zone());
    int now =
        minuteOfWeek(local.getDayOfWeek().getValue(), local.toLocalTime().toSecondOfDay() / 60);
    int close = minuteOfWeek(c.closeDay().getValue(), c.closeTime().toSecondOfDay() / 60);
    int open = minuteOfWeek(c.openDay().getValue(), c.openTime().toSecondOfDay() / 60);
    boolean closed = close <= open ? now >= close && now < open : now >= close || now < open;
    if (!closed) {
      return Optional.empty();
    }
    return Optional.of(
        "The real %s market is closed until %s %s (%s); no weekend trades"
            .formatted(symbol, c.openDay(), c.openTime(), c.zone()));
  }

  /** Minutes since Monday 00:00 for an ISO day (1 = Monday) and a minute of the day. */
  private static int minuteOfWeek(int isoDay, int minuteOfDay) {
    return ((isoDay - 1) * 24 * 60 + minuteOfDay) % MINUTES_PER_WEEK;
  }
}
