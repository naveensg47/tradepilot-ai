package ai.tradepilot.signal.pipeline;

import ai.tradepilot.risk.quiet.HolidayCalendar;
import ai.tradepilot.risk.quiet.MarketHoliday;
import ai.tradepilot.risk.quiet.QuietMarkets;
import ai.tradepilot.signal.pipeline.MarketHoursSettings.WeeklyClosure;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.temporal.TemporalAdjusters;
import java.util.Optional;
import org.springframework.stereotype.Component;

/**
 * Knows when a market's weekend really starts and ends, holidays included, and when to get ready
 * for it (ADR-0120).
 *
 * <p>Only markets with a weekly closure have a weekend gap: gold today. Bitcoin trades through, so
 * this class never says anything about it. When the Friday is a holiday the weekend starts earlier:
 * at Christmas 2026 gold's last close is Thursday 24 December at 13:45 New York time.
 */
@Component
public class WeekendPrep {

  /** Holidays in a row this can step over; far more than any calendar holds. */
  private static final int MAX_STEPS = 7;

  private final MarketHoursSettings hours;
  private final QuietMarkets quiet;
  private final WeekendPrepSettings settings;

  /**
   * @param hours the weekly closures by instrument
   * @param quiet the trader's switch
   * @param settings lead time and numbers
   */
  public WeekendPrep(MarketHoursSettings hours, QuietMarkets quiet, WeekendPrepSettings settings) {
    this.hours = hours;
    this.quiet = quiet;
    this.settings = settings;
  }

  /**
   * One weekend of a market.
   *
   * @param close its last close before the weekend
   * @param reopen when it opens again
   */
  public record Weekend(Instant close, Instant reopen) {}

  /** The numbers the prep works with. */
  public WeekendPrepSettings settings() {
    return settings;
  }

  /**
   * The weekend a market is in or heading for.
   *
   * @param symbol instrument
   * @param at the moment
   * @return the weekend, or empty for a market that never closes
   */
  public Optional<Weekend> weekend(String symbol, Instant at) {
    WeeklyClosure c = hours.weekly().get(symbol);
    if (c == null) {
      return Optional.empty();
    }
    // Last week's opening may have been moved past `at` by a Monday holiday, so start there.
    LocalDate closeDay =
        at.atZone(c.zone())
            .toLocalDate()
            .with(TemporalAdjusters.previousOrSame(c.closeDay()))
            .minusWeeks(1);
    while (true) {
      Weekend w = around(c, closeDay);
      if (w.reopen().isAfter(at)) {
        return Optional.of(w);
      }
      closeDay = closeDay.plusWeeks(1);
    }
  }

  /**
   * The weekend to get ready for now: the switch is on and the last close is at most the lead time
   * away. Empty again once the market has closed.
   *
   * @param symbol instrument
   * @param at the moment
   * @return the weekend, or empty when there is nothing to do
   */
  public Optional<Weekend> preparing(String symbol, Instant at) {
    if (!quiet.settings().weekendPrep()) {
      return Optional.empty();
    }
    return weekend(symbol, at)
        .filter(w -> !at.isBefore(w.close().minus(settings.lead())) && at.isBefore(w.close()));
  }

  /** One weekend, its ends moved by holidays on the days next to it. */
  private static Weekend around(WeeklyClosure c, LocalDate closeDay) {
    LocalDate last = closeDay;
    LocalTime closeTime = c.closeTime();
    for (int i = 0; i < MAX_STEPS; i++) {
      Optional<MarketHoliday> holiday = HolidayCalendar.on(last);
      if (holiday.isPresent() && holiday.get().goldClosed()) {
        last = last.minusDays(1);
        continue;
      }
      closeTime =
          holiday
              .map(MarketHoliday::goldCloseTime)
              .filter(early -> early.isBefore(c.closeTime()))
              .orElse(c.closeTime());
      break;
    }
    // The evening opening belongs to the next day's session; no session, no opening.
    LocalDate opening = closeDay.with(TemporalAdjusters.next(c.openDay()));
    for (int i = 0; i < MAX_STEPS; i++) {
      if (!HolidayCalendar.on(opening.plusDays(1)).map(MarketHoliday::goldClosed).orElse(false)) {
        break;
      }
      opening = opening.plusDays(1);
    }
    return new Weekend(
        last.atTime(closeTime).atZone(c.zone()).toInstant(),
        opening.atTime(c.openTime()).atZone(c.zone()).toInstant());
  }
}
