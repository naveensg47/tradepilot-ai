package ai.tradepilot.marketdata;

import ai.tradepilot.common.domain.Timeframe;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Market data settings, bound from {@code tradepilot.marketdata.*}.
 *
 * @param enabled switches candle ingestion on or off
 * @param symbol instrument to follow (v1: one instrument)
 * @param timeframe resolution code, for example {@code 1h} (TDD ADR-1)
 * @param backfillDays history loaded on first start when the table is empty
 * @param pollInterval how often to check whether a new candle has closed
 * @param staleAfterIntervals warn when no new candle arrived for this many intervals
 */
@ConfigurationProperties("tradepilot.marketdata")
public record MarketDataProperties(
    @DefaultValue("true") boolean enabled,
    @DefaultValue("BTCUSD") String symbol,
    @DefaultValue("1h") String timeframe,
    @DefaultValue("30") int backfillDays,
    @DefaultValue("15s") Duration pollInterval,
    @DefaultValue("2") int staleAfterIntervals) {

  /** Validates the configuration at startup. */
  public MarketDataProperties {
    Timeframe.fromCode(timeframe);
    if (backfillDays < 1) {
      throw new IllegalArgumentException("backfillDays must be >= 1");
    }
  }

  /** Returns the configured timeframe as an enum. */
  public Timeframe resolvedTimeframe() {
    return Timeframe.fromCode(timeframe);
  }
}
