package ai.tradepilot.signal.ailed;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Settings of the AI's own read (ADR-0037), bound from {@code tradepilot.signal.ai-led.*}.
 *
 * @param enabled {@code false} goes back to asking the AI only about code candidates (ADR-0029)
 * @param symbols instruments the AI reads itself; empty means every followed instrument
 * @param every how often the AI reads an instrument without a code candidate (aligned to the clock,
 *     for example every 15 minutes at :00, :15, :30, :45); the budget decides how often fits
 * @param budgetShare share of the daily AI budget these reads may use, so code candidates can still
 *     be judged late in the day
 * @param minFirstTargetPoints smallest first target (TP1) worth a trade per instrument, in price
 *     points; covers the round-trip costs with something left over
 * @param costPoints round-trip trading costs per instrument in price points (fees, tax, slippage),
 *     told to the AI so its targets pay more than the costs
 */
@ConfigurationProperties("tradepilot.signal.ai-led")
public record AiLedSettings(
    @DefaultValue("true") boolean enabled,
    @DefaultValue("XAUTUSD") List<String> symbols,
    @DefaultValue("15m") Duration every,
    @DefaultValue("0.8") BigDecimal budgetShare,
    Map<String, BigDecimal> minFirstTargetPoints,
    Map<String, BigDecimal> costPoints) {

  /** Validates the settings and copies the collections. */
  public AiLedSettings {
    symbols = symbols == null ? List.of() : List.copyOf(symbols);
    minFirstTargetPoints =
        minFirstTargetPoints == null ? Map.of() : Map.copyOf(minFirstTargetPoints);
    costPoints = costPoints == null ? Map.of() : Map.copyOf(costPoints);
    if (every == null || every.compareTo(Duration.ofMinutes(1)) < 0) {
      throw new IllegalArgumentException("ai-led.every must be at least 1 minute");
    }
    if (budgetShare == null
        || budgetShare.signum() <= 0
        || budgetShare.compareTo(BigDecimal.ONE) > 0) {
      throw new IllegalArgumentException("ai-led.budget-share must be above 0 and at most 1");
    }
  }

  /**
   * The defaults: on for gold, every 15 minutes, up to 80% of the budget, gold TP1 at least 5
   * points with about 3 points of costs.
   *
   * @return the settings
   */
  public static AiLedSettings defaults() {
    return new AiLedSettings(
        true,
        List.of("XAUTUSD"),
        Duration.ofMinutes(15),
        new BigDecimal("0.8"),
        Map.of("XAUTUSD", BigDecimal.valueOf(5), "BTCUSD", BigDecimal.valueOf(100)),
        Map.of("XAUTUSD", BigDecimal.valueOf(3), "BTCUSD", BigDecimal.valueOf(60)));
  }

  /**
   * The AI's own read off: the pipeline behaves as before ADR-0037.
   *
   * @return the settings
   */
  public static AiLedSettings off() {
    return new AiLedSettings(
        false, List.of(), Duration.ofMinutes(15), BigDecimal.ONE, Map.of(), Map.of());
  }

  /**
   * Is this instrument read by the AI itself?
   *
   * @param symbol instrument symbol
   * @return {@code true} when on and the instrument is listed (or the list is empty)
   */
  public boolean covers(String symbol) {
    return enabled && (symbols.isEmpty() || symbols.contains(symbol));
  }

  /**
   * Smallest first target for one instrument.
   *
   * @param symbol instrument symbol
   * @return points, or {@code null} when none is set
   */
  public BigDecimal minFirstTargetOf(String symbol) {
    return minFirstTargetPoints.get(symbol);
  }

  /**
   * Round-trip costs for one instrument.
   *
   * @param symbol instrument symbol
   * @return points, or {@code null} when not set
   */
  public BigDecimal costOf(String symbol) {
    return costPoints.get(symbol);
  }
}
