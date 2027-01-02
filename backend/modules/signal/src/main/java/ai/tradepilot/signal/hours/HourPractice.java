package ai.tradepilot.signal.hours;

import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.marketdata.CandleRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;

/**
 * The hour rules' practice (ADR-0209): what each would have made on a day, worked out from the real
 * market's stored candles with costs. Because it reads history, days on which the app was off count
 * too, once their candles were fetched.
 */
@Component
public class HourPractice {

  private final CandleRepository candles;
  private final Clock clock;

  /** Finished days never change, so each is worked out once. */
  private final Map<Key, Day> finished = new ConcurrentHashMap<>();

  /**
   * @param candles stored candles of the real market
   * @param clock time source
   */
  public HourPractice(CandleRepository candles, Clock clock) {
    this.candles = candles;
    this.clock = clock;
  }

  /** One rule on one day. */
  private record Key(HourRule rule, LocalDate day) {}

  /**
   * What a rule did on a day.
   *
   * @param day the New York day
   * @param movePct the move it looked at, percent
   * @param direction the trade's side, or {@code null} when the move was too small
   * @param resultPct the trade's result after costs, percent of the price; {@code null} without one
   */
  public record Day(LocalDate day, double movePct, Direction direction, Double resultPct) {}

  /**
   * The finished days of a rule, oldest first. Days without complete prices are left out.
   *
   * @param rule the rule
   * @param from first New York day
   * @return the days
   */
  public List<Day> since(HourRule rule, LocalDate from) {
    Instant now = clock.instant();
    return from.datesUntil(now.atZone(HourRule.ZONE).toLocalDate().plusDays(1))
        .filter(rule::tradesOn)
        .filter(day -> !rule.endOn(day).toInstant().isAfter(now))
        .flatMap(day -> day(rule, day).stream())
        .toList();
  }

  /**
   * What a rule says at its hour of a day.
   *
   * @param rule the rule
   * @param day the New York day
   * @return the plan, or empty when a price it needs is missing
   */
  Optional<HourPlan> plan(HourRule rule, LocalDate day) {
    Instant start = rule.startOn(day).toInstant();
    Optional<Candle> before =
        closingAt(rule.symbol(), start.minus(Duration.ofMinutes(rule.lookBackMinutes())));
    Optional<Candle> now = closingAt(rule.symbol(), start);
    if (before.isEmpty() || now.isEmpty()) {
      return Optional.empty();
    }
    double usual = 0;
    if (rule.limits().byUsualRange()) {
      Instant today = start.atZone(ZoneOffset.UTC).truncatedTo(ChronoUnit.DAYS).toInstant();
      Instant first = today.minus(Duration.ofDays(HourPlan.RANGE_DAYS));
      Optional<Double> range =
          HourPlan.usualRange(candles.findRange(rule.symbol(), Timeframe.H1, first, today), first);
      if (range.isEmpty()) {
        return Optional.empty();
      }
      usual = range.get();
    }
    return Optional.of(
        HourPlan.of(
            rule, before.get().close().doubleValue(), now.get().close().doubleValue(), usual));
  }

  /** A finished day, or empty while its candles are not complete. */
  private Optional<Day> day(HourRule rule, LocalDate day) {
    Key key = new Key(rule, day);
    Day known = finished.get(key);
    if (known != null) {
      return Optional.of(known);
    }
    Optional<HourPlan> plan = plan(rule, day);
    if (plan.isEmpty()) {
      return Optional.empty();
    }
    HourPlan p = plan.get();
    Double result = null;
    if (p.direction() != null) {
      Instant start = rule.startOn(day).toInstant();
      Instant end = rule.endOn(day).toInstant();
      List<Candle> held = candles.findRange(rule.symbol(), HourPlan.FRAME, start, end);
      long expected = Duration.between(start, end).dividedBy(HourPlan.FRAME.duration());
      if (held.size() < expected) {
        return Optional.empty();
      }
      result = p.result(rule, held);
    }
    Day done = new Day(day, p.movePct(), p.direction(), result);
    finished.put(key, done);
    return Optional.of(done);
  }

  /** The candle that closed at a moment. */
  private Optional<Candle> closingAt(String symbol, Instant at) {
    return candles
        .findRange(symbol, HourPlan.FRAME, at.minus(HourPlan.FRAME.duration()), at)
        .stream()
        .findFirst();
  }
}
