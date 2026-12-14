package ai.tradepilot.risk.shared;

import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.risk.discipline.TradeLedger.OpenTrade;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.OptionalDouble;

/**
 * The shared risk cap (ADR-0061). Pure, so every case is unit-tested.
 *
 * <p>An open trade on another market is "the same bet" as a new trade when the two markets' recent
 * hourly moves correlate at least {@code minCorrelation} and the trades point the same way through
 * that link: the same side when they move together, opposite sides when they move against each
 * other. Trades on one bet may risk together at most {@code capMultiple} times the per-trade risk,
 * so the new trade is sized down to what is left. A trade on an unrelated market, or a hedge, is
 * not touched.
 */
public final class SharedRiskRule {

  private SharedRiskRule() {}

  /**
   * The outcome.
   *
   * @param riskPct risk allowed for the new trade, in percent of equity (0 when nothing is left)
   * @param why what was shared and how much is left, or {@code null} when the cap did not apply
   */
  public record Result(BigDecimal riskPct, String why) {

    /**
     * {@code true} when the cap lowered the risk.
     *
     * @return whether a reason was given
     */
    public boolean applied() {
      return why != null;
    }
  }

  /**
   * Applies the cap to one new trade.
   *
   * @param symbol the new trade's instrument
   * @param direction its side
   * @param risk the risk it would otherwise get, in percent
   * @param perTrade the account's per-trade risk, in percent
   * @param open the account's open trades
   * @param comovement recent correlations
   * @param settings threshold and cap
   * @return the risk to use, with the reason when it was lowered
   */
  public static Result apply(
      String symbol,
      Direction direction,
      BigDecimal risk,
      BigDecimal perTrade,
      List<OpenTrade> open,
      Comovement comovement,
      SharedRiskSettings settings) {
    BigDecimal used = BigDecimal.ZERO;
    List<String> linked = new ArrayList<>();
    for (OpenTrade t : open) {
      if (t.symbol().equals(symbol) || t.riskPct() == null || t.direction() == null) {
        continue;
      }
      OptionalDouble c = comovement.correlation(symbol, t.symbol());
      if (c.isEmpty() || Math.abs(c.getAsDouble()) < settings.minCorrelation()) {
        continue;
      }
      boolean together = c.getAsDouble() > 0;
      boolean sameWay = (t.direction() == direction) == together;
      if (sameWay) {
        used = used.add(t.riskPct());
        linked.add(
            "%s %s (moves %s, correlation %s)"
                .formatted(
                    t.symbol(),
                    t.direction(),
                    together ? "together" : "opposite",
                    String.format(Locale.ROOT, "%.2f", c.getAsDouble())));
      }
    }
    if (linked.isEmpty()) {
      return new Result(risk, null);
    }
    BigDecimal cap =
        perTrade
            .multiply(BigDecimal.valueOf(settings.capMultiple()))
            .setScale(4, RoundingMode.DOWN);
    BigDecimal left = cap.subtract(used).max(BigDecimal.ZERO);
    if (left.compareTo(risk) >= 0) {
      return new Result(risk, null);
    }
    return new Result(
        left.stripTrailingZeros(),
        "Same bet as the open %s: together at most %s%% risk, %s%% already used, so this trade"
                .formatted(
                    String.join(" and ", linked),
                    cap.stripTrailingZeros().toPlainString(),
                    used.stripTrailingZeros().toPlainString())
            + " gets %s%%.".formatted(left.stripTrailingZeros().toPlainString()));
  }
}
