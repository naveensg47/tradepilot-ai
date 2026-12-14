package ai.tradepilot.risk.shared;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Settings for the shared risk cap (ADR-0061), under {@code tradepilot.discipline.shared-risk}.
 *
 * @param enabled switch the cap on or off
 * @param minCorrelation two markets whose hourly moves correlate at least this much (either way)
 *     count as one bet
 * @param capMultiple trades on one bet may risk together at most this many times the per-trade risk
 * @param lookback how much hourly history the correlation is measured on
 * @param refresh how long a measured correlation is reused
 */
@ConfigurationProperties("tradepilot.discipline.shared-risk")
public record SharedRiskSettings(
    @DefaultValue("true") boolean enabled,
    @DefaultValue("0.5") double minCorrelation,
    @DefaultValue("1.5") double capMultiple,
    @DefaultValue("72h") Duration lookback,
    @DefaultValue("15m") Duration refresh) {

  /** Keeps the numbers sensible. */
  public SharedRiskSettings {
    minCorrelation = Math.min(1, Math.max(0, minCorrelation));
    capMultiple = Math.max(1, capMultiple);
    lookback = lookback == null || lookback.toHours() < 12 ? Duration.ofHours(72) : lookback;
    refresh = refresh == null || refresh.isNegative() ? Duration.ofMinutes(15) : refresh;
  }

  /**
   * The defaults, for tests.
   *
   * @return settings as in application.yml
   */
  public static SharedRiskSettings defaults() {
    return new SharedRiskSettings(true, 0.5, 1.5, Duration.ofHours(72), Duration.ofMinutes(15));
  }
}
