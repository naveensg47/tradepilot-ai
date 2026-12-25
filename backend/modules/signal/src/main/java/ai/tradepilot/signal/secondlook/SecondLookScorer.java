package ai.tradepilot.signal.secondlook;

import ai.tradepilot.common.domain.Candle;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * Decides what became of a trade after its second look (ADR-0134), from 1 minute candles. Pure
 * logic, and the same rule for entered and skipped trades, so the two can be compared: the whole
 * trade ends at the first target or at the stop, whichever comes first. When one minute touches
 * both, the stop counts.
 */
public final class SecondLookScorer {

  private SecondLookScorer() {}

  /**
   * A decided look.
   *
   * @param outcome what came first
   * @param points points won or lost per unit, before costs
   * @param at when
   */
  public record Result(SecondLookOutcome outcome, BigDecimal points, Instant at) {}

  /**
   * Follows one look.
   *
   * @param look the look
   * @param candles closed 1 minute candles from the look on, oldest first
   * @param followFor how long it is followed
   * @return the result, or empty while it is open
   */
  public static Optional<Result> score(SecondLook look, List<Candle> candles, Duration followFor) {
    int sign = look.direction().sign();
    Instant end = look.lookedAt().plus(followFor);
    BigDecimal last = null;
    for (Candle c : candles) {
      if (c.openTime().isBefore(look.lookedAt())) {
        continue; // partly from before the entry: its high and low prove nothing
      }
      if (!c.openTime().isBefore(end)) {
        return last == null
            ? Optional.empty()
            : Optional.of(new Result(SecondLookOutcome.RAN_OUT, points(look, last), end));
      }
      BigDecimal worst = sign > 0 ? c.low() : c.high();
      BigDecimal best = sign > 0 ? c.high() : c.low();
      if (reached(look.stop(), worst, -sign)) {
        return Optional.of(
            new Result(SecondLookOutcome.STOP, points(look, look.stop()), c.closeTime()));
      }
      if (reached(look.target1(), best, sign)) {
        return Optional.of(
            new Result(SecondLookOutcome.TARGET, points(look, look.target1()), c.closeTime()));
      }
      last = c.close();
    }
    return Optional.empty();
  }

  /** Whether the price got to a level that lies in the direction of {@code sign}. */
  private static boolean reached(BigDecimal level, BigDecimal price, int sign) {
    return price.subtract(level).signum() * sign >= 0;
  }

  /** Points won or lost when leaving at a price. */
  private static BigDecimal points(SecondLook look, BigDecimal exit) {
    return exit.subtract(look.entry()).multiply(BigDecimal.valueOf(look.direction().sign()));
  }
}
