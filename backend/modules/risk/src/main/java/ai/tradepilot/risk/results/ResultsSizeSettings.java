package ai.tradepilot.risk.results;

import java.math.BigDecimal;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Settings for sizing by recent results (ADR-0138), under {@code
 * tradepilot.discipline.results-size}.
 *
 * @param enabled {@code false} gives every market and trade type its usual size, as before
 * @param window how many of the newest closed trades the average is taken over
 * @param minTrades fewer closed trades than this say too little, so nothing is cut
 * @param cutBelowR the size is halved once the average result falls below this, in multiples of the
 *     risk
 * @param restoreAtR the usual size returns once the average is back at this or above; higher than
 *     {@code cutBelowR}, so one trade does not switch the size back and forth
 * @param share share of the usual size a losing market and type gets, above 0 and at most 1
 * @param floor the smallest share of the usual size this rule may lead to together with the safety
 *     modes (ADR-0127), so the cuts do not pile up into tiny orders
 */
@ConfigurationProperties("tradepilot.discipline.results-size")
public record ResultsSizeSettings(
    @DefaultValue("true") boolean enabled,
    @DefaultValue("10") int window,
    @DefaultValue("8") int minTrades,
    @DefaultValue("-0.1") BigDecimal cutBelowR,
    @DefaultValue("0.1") BigDecimal restoreAtR,
    @DefaultValue("0.5") BigDecimal share,
    @DefaultValue("0.25") BigDecimal floor) {

  /** Keeps the numbers in range, so a typo can never raise risk above the usual size. */
  public ResultsSizeSettings {
    window = Math.clamp(window, 1, 50);
    minTrades = Math.clamp(minTrades, 1, window);
    restoreAtR = restoreAtR.max(cutBelowR);
    share = inRange(share, "0.5");
    floor = inRange(floor, "0.25");
  }

  /**
   * The defaults, for tests.
   *
   * @return settings as in application.yml
   */
  public static ResultsSizeSettings defaults() {
    return new ResultsSizeSettings(
        true,
        10,
        8,
        new BigDecimal("-0.1"),
        new BigDecimal("0.1"),
        new BigDecimal("0.5"),
        new BigDecimal("0.25"));
  }

  /** The value when it is in (0, 1], else the fallback. */
  private static BigDecimal inRange(BigDecimal value, String fallback) {
    return value == null || value.signum() <= 0 || value.compareTo(BigDecimal.ONE) > 0
        ? new BigDecimal(fallback)
        : value;
  }
}
