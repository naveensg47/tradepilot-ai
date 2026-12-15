package ai.tradepilot.backtest.research.health;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Daily health check of adopted strategies, under {@code tradepilot.research.health} (ADR-0067).
 *
 * @param enabled run the daily check
 * @param cron when, in {@code zone} (default 07:00, after the 06:30 nightly review)
 * @param zone time zone of {@code cron}
 * @param days days of fresh candles replayed
 * @param minTrades fewest trades in those days to judge at all
 * @param autoAdapt replace a weakening or broken strategy with a better one found by a focused
 *     search, and stop a broken one when none is found; off means only suggest
 * @param searchYears years of history the focused search uses
 */
@ConfigurationProperties("tradepilot.research.health")
public record HealthSettings(
    @DefaultValue("true") boolean enabled,
    @DefaultValue("0 0 7 * * *") String cron,
    @DefaultValue("Asia/Kolkata") String zone,
    @DefaultValue("90") int days,
    @DefaultValue("8") int minTrades,
    @DefaultValue("true") boolean autoAdapt,
    @DefaultValue("1") int searchYears) {

  /** Validates the settings at startup. */
  public HealthSettings {
    if (days < 30 || days > 365 || minTrades < 3 || searchYears < 1 || searchYears > 5) {
      throw new IllegalArgumentException(
          "tradepilot.research.health: days 30-365, min-trades at least 3, search-years 1-5");
    }
  }

  /**
   * The defaults, for tests.
   *
   * @return settings
   */
  public static HealthSettings defaults() {
    return new HealthSettings(true, "0 0 7 * * *", "Asia/Kolkata", 90, 8, true, 1);
  }
}
