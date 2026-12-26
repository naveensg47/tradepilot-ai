package ai.tradepilot.signal.tradereview;

import ai.tradepilot.common.domain.Candle;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * Measures what the price did during a trade and after it (ADR-0135). Pure logic. These numbers
 * come from the candles, not from the AI, so a repeating pattern rests on facts.
 */
public final class PricePath {

  private PricePath() {}

  /**
   * While the trade was open.
   *
   * @param best furthest in its favour, points from the entry, never below zero
   * @param worst furthest against it, points from the entry, never below zero
   */
  public record During(BigDecimal best, BigDecimal worst) {}

  /**
   * After the exit.
   *
   * @param target1 whether the first target was reached
   * @param best furthest the trade's way, points from the exit, never below zero
   * @param worst furthest the other way, up to the first target when that came
   */
  public record After(boolean target1, BigDecimal best, BigDecimal worst) {}

  /**
   * Measures the open trade. Candles that also cover time before the entry or after the exit are
   * left out, because their high and low may lie outside the trade; the exit itself always counts.
   *
   * @param trade the trade
   * @param candles candles, oldest first
   * @return the best and worst points
   */
  public static During during(ClosedTrade trade, List<Candle> candles) {
    BigDecimal best = trade.points().max(BigDecimal.ZERO);
    BigDecimal worst = trade.points().negate().max(BigDecimal.ZERO);
    for (Candle c : candles) {
      if (c.openTime().isBefore(trade.openedAt()) || c.closeTime().isAfter(trade.closedAt())) {
        continue;
      }
      best = best.max(good(trade, trade.entry(), c));
      worst = worst.max(bad(trade, trade.entry(), c));
    }
    return new During(best, worst);
  }

  /**
   * Measures the time after the exit.
   *
   * @param trade the trade
   * @param candles closed candles, oldest first
   * @param end end of the time followed
   * @return the result, or empty without a candle in that time
   */
  public static Optional<After> after(ClosedTrade trade, List<Candle> candles, Instant end) {
    BigDecimal best = BigDecimal.ZERO;
    BigDecimal worst = BigDecimal.ZERO;
    boolean reached = false;
    boolean seen = false;
    for (Candle c : candles) {
      if (c.openTime().isBefore(trade.closedAt()) || c.closeTime().isAfter(end)) {
        continue;
      }
      seen = true;
      best = best.max(good(trade, trade.exit(), c));
      if (!reached) {
        worst = worst.max(bad(trade, trade.exit(), c));
        reached =
            trade.target1() != null
                && good(trade, trade.exit(), c).compareTo(trade.gain(trade.exit(), trade.target1()))
                    >= 0;
      }
    }
    return seen ? Optional.of(new After(reached, best, worst)) : Optional.empty();
  }

  /** The candle's best price for the trade, as points from a price. */
  private static BigDecimal good(ClosedTrade t, BigDecimal from, Candle c) {
    return t.gain(from, t.direction().sign() > 0 ? c.high() : c.low());
  }

  /** The candle's worst price for the trade, as points against it from a price. */
  private static BigDecimal bad(ClosedTrade t, BigDecimal from, Candle c) {
    return t.gain(from, t.direction().sign() > 0 ? c.low() : c.high()).negate();
  }
}
