package ai.tradepilot.risk.quiet;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * The trader's quiet-market switches and the holiday guard built on them (ADR-0119). The switches
 * are kept in the database and cached in memory, so a candle close or a price tick never waits on a
 * query.
 */
@Service
public class QuietMarkets {

  private static final Logger log = LoggerFactory.getLogger(QuietMarkets.class);

  /** How many days ahead {@link #upcoming} looks: a year always holds every holiday. */
  private static final int LOOK_AHEAD_DAYS = 370;

  private final QuietMarketRepository repository;
  private final Clock clock;
  private final AtomicReference<QuietMarketSettings> cached = new AtomicReference<>();

  /**
   * @param repository the stored switches
   * @param clock time source
   */
  public QuietMarkets(QuietMarketRepository repository, Clock clock) {
    this.repository = repository;
    this.clock = clock;
  }

  /**
   * The switches now. A database error falls back to the defaults, which are the careful choice.
   *
   * @return the switches
   */
  public QuietMarketSettings settings() {
    QuietMarketSettings value = cached.get();
    if (value != null) {
      return value;
    }
    try {
      value = repository.find().orElseGet(QuietMarketSettings::defaults);
      cached.set(value);
      return value;
    } catch (RuntimeException e) {
      log.warn("Quiet-market switches unreadable, using the defaults: {}", e.getMessage());
      return QuietMarketSettings.defaults();
    }
  }

  /**
   * Changes the switches; they apply at once.
   *
   * @param settings the new switches
   * @return the switches as stored
   */
  public QuietMarketSettings change(QuietMarketSettings settings) {
    repository.save(settings, clock.instant());
    cached.set(settings);
    log.info(
        "Quiet markets changed by the trader: holidays {}, weekend prep {}, scalp to swing {}",
        settings.holidayMode(),
        settings.weekendPrep() ? "on" : "off",
        settings.scalpToSwing() ? "on" : "off");
    return settings;
  }

  /**
   * The holiday at a moment and what the autopilot does on it.
   *
   * @param at the moment
   * @return the holiday, or empty on a normal day or with the guard off
   */
  public Optional<HolidayStatus> holidayAt(Instant at) {
    return statusOf(HolidayCalendar.tradingDay(at));
  }

  /**
   * The next holidays, the running one left out.
   *
   * @param at the moment to look from
   * @param count how many at most
   * @return the holidays, soonest first; empty with the guard off
   */
  public List<HolidayStatus> upcoming(Instant at, int count) {
    List<HolidayStatus> found = new ArrayList<>();
    LocalDate day = HolidayCalendar.tradingDay(at);
    for (int i = 1; i <= LOOK_AHEAD_DAYS && found.size() < count; i++) {
      statusOf(day.plusDays(i)).ifPresent(found::add);
    }
    return found;
  }

  /** What the guard does on a trading day. */
  private Optional<HolidayStatus> statusOf(LocalDate day) {
    return HolidayCalendar.on(day)
        .flatMap(h ->
            Optional.ofNullable(settings().holidayMode().actionOn(h.kind()))
                .map(action ->
                    new HolidayStatus(
                        h.name(),
                        day,
                        action,
                        HolidayCalendar.endOf(day.minusDays(1)),
                        HolidayCalendar.endOf(day))));
  }
}
