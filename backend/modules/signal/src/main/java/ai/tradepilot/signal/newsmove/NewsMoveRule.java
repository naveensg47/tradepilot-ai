package ai.tradepilot.signal.newsmove;

import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.common.domain.TakerTrade;
import ai.tradepilot.context.calendar.EconomicEvent;
import ai.tradepilot.context.impact.NewsKind;
import ai.tradepilot.signal.levels.TradeLevels;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

/**
 * The tested rule (ADR-0168), without any side effects. Its numbers are constants, because changing
 * them starts a different, untested rule.
 */
public final class NewsMoveRule {

  /** Most a news trade may risk, percent of the balance, whatever the trader's own setting. */
  public static final BigDecimal MAX_RISK_PCT = BigDecimal.ONE;

  /** How long after the release the price is read. */
  static final Duration WAIT = Duration.ofSeconds(5);

  /** The news that was tested. */
  private static final Set<NewsKind> KINDS = Set.of(NewsKind.FOMC, NewsKind.CPI, NewsKind.JOBS);

  /** The first move must be at least this big, percent of the price. */
  private static final BigDecimal MIN_MOVE_PCT = new BigDecimal("0.1");

  /** Stop and target distance, percent of the entry price. */
  private static final BigDecimal DISTANCE_PCT = new BigDecimal("0.8");

  /**
   * How far beyond the price the order may still fill, percent: prices run in these seconds, and a
   * limit exactly at the last price would often be left behind.
   */
  private static final BigDecimal ROOM_PCT = new BigDecimal("0.05");

  private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

  private NewsMoveRule() {}

  /**
   * Whether an event is one of the tested releases. The Fed's press conference starts half an hour
   * after its decision and was not tested.
   *
   * @param event a calendar event
   * @return its kind, or empty
   */
  static Optional<NewsKind> tested(EconomicEvent event) {
    if (event.title().toLowerCase(Locale.ROOT).contains("press conference")) {
      return Optional.empty();
    }
    return NewsKind.of(event.title()).filter(KINDS::contains);
  }

  /**
   * The last price before the release.
   *
   * @param trades trades of the real market, in any order
   * @param release when the news came out
   * @return the price, or empty when no trade before it is known
   */
  static Optional<BigDecimal> priceBefore(List<TakerTrade> trades, Instant release) {
    return trades.stream()
        .filter(t -> t.at().isBefore(release))
        .max(Comparator.comparing(TakerTrade::at))
        .map(TakerTrade::price);
  }

  /**
   * The move from one price to another.
   *
   * @param before price before the release
   * @param after price after it
   * @return the move in percent, negative when the price fell
   */
  static BigDecimal movePct(BigDecimal before, BigDecimal after) {
    return after.subtract(before).multiply(HUNDRED).divide(before, 3, RoundingMode.HALF_UP);
  }

  /**
   * Which way to trade.
   *
   * @param movePct the first move in percent
   * @return with the move, or empty when it is too small
   */
  static Optional<Direction> direction(BigDecimal movePct) {
    if (movePct.abs().compareTo(MIN_MOVE_PCT) < 0) {
      return Optional.empty();
    }
    return Optional.of(movePct.signum() > 0 ? Direction.LONG : Direction.SHORT);
  }

  /**
   * Entry, stop and target. The rule has one target, so all three are the same.
   *
   * @param direction long or short
   * @param price the price 5 seconds after the release
   * @param tick the instrument's tick size
   * @return the levels, rounded to the tick
   */
  static TradeLevels levels(Direction direction, BigDecimal price, BigDecimal tick) {
    BigDecimal entry = away(price, ROOM_PCT, direction.sign(), tick);
    BigDecimal stop = away(entry, DISTANCE_PCT, -direction.sign(), tick);
    BigDecimal target = away(entry, DISTANCE_PCT, direction.sign(), tick);
    BigDecimal risk = entry.subtract(stop).abs();
    return new TradeLevels(
        entry,
        stop,
        target,
        target,
        target,
        risk,
        target.subtract(entry).abs().divide(risk, 2, RoundingMode.HALF_UP),
        null);
  }

  /** A price moved by a percentage of itself, up or down, rounded to whole ticks. */
  private static BigDecimal away(BigDecimal price, BigDecimal pct, int sign, BigDecimal tick) {
    BigDecimal by = price.multiply(pct).multiply(BigDecimal.valueOf(sign)).divide(HUNDRED);
    return price.add(by).divide(tick, 0, RoundingMode.HALF_UP).multiply(tick);
  }
}
