package ai.tradepilot.signal.pipeline;

import ai.tradepilot.signal.pipeline.MarketHoursSettings.WeeklyClosure;
import java.time.Instant;
import java.time.ZonedDateTime;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * Tells whether an instrument's underlying market is closed at a moment (ADR-0029, "gold weekend
 * pause"), and whether the trader's weekend pause for every instrument is running (ADR-0048).
 */
@Component
public class MarketHours {

  private static final int MINUTES_PER_WEEK = 7 * 24 * 60;

  private final MarketHoursSettings settings;
  private final WeekendPause weekendPause;

  /**
   * Weekly closures only, without the weekend pause (tests).
   *
   * @param settings weekly closures
   */
  public MarketHours(MarketHoursSettings settings) {
    this(settings, null);
  }

  /**
   * @param settings weekly closures
   * @param weekendPause the trader's weekend pause for every instrument, or {@code null}
   */
  @Autowired
  public MarketHours(MarketHoursSettings settings, WeekendPause weekendPause) {
    this.settings = settings;
    this.weekendPause = weekendPause;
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
    if (c != null && inside(c, at)) {
      return Optional.of(
          "The real %s market is closed until %s %s (%s); no weekend trades"
              .formatted(symbol, c.openDay(), c.openTime(), c.zone()));
    }
    if (weekendPause != null && inside(weekendPause.window(), at) && weekendPause.isOn()) {
      WeeklyClosure w = weekendPause.window();
      return Optional.of(
          "Weekend pause: no new trades until %s %s (%s); switch it off in Settings"
              .formatted(w.openDay(), w.openTime(), w.zone()));
    }
    return Optional.empty();
  }

  /** Whether a moment falls inside a weekly closure. */
  static boolean inside(WeeklyClosure c, Instant at) {
    ZonedDateTime local = at.atZone(c.zone());
    int now =
        minuteOfWeek(local.getDayOfWeek().getValue(), local.toLocalTime().toSecondOfDay() / 60);
    int close = minuteOfWeek(c.closeDay().getValue(), c.closeTime().toSecondOfDay() / 60);
    int open = minuteOfWeek(c.openDay().getValue(), c.openTime().toSecondOfDay() / 60);
    return close <= open ? now >= close && now < open : now >= close || now < open;
  }

  /** Minutes since Monday 00:00 for an ISO day (1 = Monday) and a minute of the day. */
  private static int minuteOfWeek(int isoDay, int minuteOfDay) {
    return ((isoDay - 1) * 24 * 60 + minuteOfDay) % MINUTES_PER_WEEK;
  }
}
