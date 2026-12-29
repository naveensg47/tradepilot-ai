package ai.tradepilot.signal.pipeline;

import ai.tradepilot.risk.quiet.HolidayCalendar;
import ai.tradepilot.risk.quiet.HolidayStatus;
import ai.tradepilot.risk.quiet.QuietMarkets;
import ai.tradepilot.signal.pipeline.MarketHoursSettings.WeeklyClosure;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * Tells whether an instrument's underlying market is closed at a moment (ADR-0029, "gold weekend
 * pause"), and whether the trader's weekend pause for every instrument is running (ADR-0048), a
 * holiday pauses new trades (ADR-0119) or a market is about to close for the weekend (ADR-0120).
 */
@Component
public class MarketHours {

  /** How far {@link #closure} looks for the reopening: longer than any holiday weekend. */
  static final Duration LOOK_AHEAD = Duration.ofDays(14);

  /** Markets open on a quarter of an hour, so the reopening is searched in these steps. */
  private static final Duration STEP = Duration.ofMinutes(15);

  private static final int MINUTES_PER_WEEK = 7 * 24 * 60;
  private static final DateTimeFormatter CLOCK =
      DateTimeFormatter.ofPattern("EEE d MMM HH:mm", Locale.ENGLISH);

  private final MarketHoursSettings settings;
  private final WeekendPause weekendPause;
  private final WeekendPrep weekendPrep;
  private final QuietMarkets quiet;

  /**
   * Weekly closures only, without the weekend pause (tests).
   *
   * @param settings weekly closures
   */
  public MarketHours(MarketHoursSettings settings) {
    this(settings, null);
  }

  /**
   * Weekly closures and the weekend pause, without holidays or the weekend prep (tests).
   *
   * @param settings weekly closures
   * @param weekendPause the trader's weekend pause for every instrument, or {@code null}
   */
  public MarketHours(MarketHoursSettings settings, WeekendPause weekendPause) {
    this(settings, weekendPause, null, null);
  }

  /**
   * @param settings weekly closures
   * @param weekendPause the trader's weekend pause for every instrument, or {@code null}
   * @param weekendPrep when a market's weekend starts, holidays included, or {@code null}
   * @param quiet the holiday guard, or {@code null}
   */
  @Autowired
  public MarketHours(
      MarketHoursSettings settings,
      WeekendPause weekendPause,
      WeekendPrep weekendPrep,
      QuietMarkets quiet) {
    this.settings = settings;
    this.weekendPause = weekendPause;
    this.weekendPrep = weekendPrep;
    this.quiet = quiet;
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
    Optional<String> longWeekend = longWeekend(symbol, at);
    if (longWeekend.isPresent()) {
      return longWeekend;
    }
    if (weekendPause != null && inside(weekendPause.window(), at) && weekendPause.isOn()) {
      WeeklyClosure w = weekendPause.window();
      return Optional.of(
          "Weekend pause: no new trades until %s %s (%s); switch it off in Settings"
              .formatted(w.openDay(), w.openTime(), w.zone()));
    }
    if (quiet != null) {
      return quiet
          .holidayAt(at)
          .filter(HolidayStatus::pauses)
          .map(h ->
              "Holiday guard: no new trades on %s, until %s; change it in Settings"
                  .formatted(h.name(), clock(h.endsAt(), HolidayCalendar.ZONE)));
    }
    return Optional.empty();
  }

  /**
   * The closure a market is in, with the moment reads really start again: a holiday that runs into
   * a weekend counts as one closure.
   *
   * @param symbol instrument symbol
   * @param at the moment
   * @return the closure, or empty when the market is open
   */
  public Optional<MarketClosure> closure(String symbol, Instant at) {
    return closedReason(symbol, at)
        .map(reason -> new MarketClosure(symbol, reason, holidayName(at), reopening(symbol, at)));
  }

  /** The holiday that pauses new trades at a moment, or {@code null}. */
  private String holidayName(Instant at) {
    return quiet == null
        ? null
        : quiet.holidayAt(at).filter(HolidayStatus::pauses).map(HolidayStatus::name).orElse(null);
  }

  /** The first open quarter of an hour after a moment, or {@code null} when none is near. */
  private Instant reopening(String symbol, Instant at) {
    long step = STEP.toSeconds();
    Instant next = Instant.ofEpochSecond((at.getEpochSecond() / step + 1) * step);
    for (Instant end = at.plus(LOOK_AHEAD); next.isBefore(end); next = next.plus(STEP)) {
      if (closedReason(symbol, next).isEmpty()) {
        return next;
      }
    }
    return null;
  }

  /**
   * A closure the weekly times do not know: the market shut early for a holiday weekend, or it is
   * about to close and open trades are being made ready (ADR-0120), so a new one makes no sense.
   */
  private Optional<String> longWeekend(String symbol, Instant at) {
    if (weekendPrep == null) {
      return Optional.empty();
    }
    WeekendPrep.Weekend w = weekendPrep.weekend(symbol, at).orElse(null);
    if (w == null) {
      return Optional.empty();
    }
    ZoneId zone = settings.weekly().get(symbol).zone();
    if (!at.isBefore(w.close())) {
      return Optional.of(
          "The real %s market is closed for a long weekend until %s; no new trades"
              .formatted(symbol, clock(w.reopen(), zone)));
    }
    return weekendPrep
        .preparing(symbol, at)
        .map(x ->
            "Getting ready for the weekend: the real %s market closes at %s; no new trades"
                .formatted(symbol, clock(x.close(), zone)));
  }

  /** A moment in a market's own time, for example {@code Sun 27 Dec 18:00 (America/New_York)}. */
  private static String clock(Instant at, ZoneId zone) {
    return CLOCK.format(at.atZone(zone)) + " (" + zone + ")";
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
