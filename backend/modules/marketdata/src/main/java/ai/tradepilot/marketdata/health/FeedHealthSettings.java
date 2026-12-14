package ai.tradepilot.marketdata.health;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Latency watchdog thresholds, bound from {@code tradepilot.marketdata.health.*} (ADR-0020). One
 * second fits 15-minute and 1-hour candles: 250 ms would trip on normal home-internet jitter, and
 * the old 30-second "stale" rule is far too slow to trust a price for an entry.
 *
 * @param maxLagP95 trip when the 95th percentile of feed lag over {@code window} is above this
 * @param window how far back the lag percentile looks
 * @param maxSilence trip when no price at all arrived for this long
 * @param maxClockAhead a lag below minus this means the host clock runs ahead of the exchange (the
 *     host needs NTP), which also trips
 * @param slowAck an order acknowledgement slower than this counts as slow (Phase 2c)
 * @param maxSlowAcksPerHour this many slow acknowledgements within an hour trips
 * @param recoverAfter healthy this long in a row before entries resume by themselves
 */
@ConfigurationProperties("tradepilot.marketdata.health")
public record FeedHealthSettings(
    @DefaultValue("2500ms") Duration maxLagP95,
    @DefaultValue("10s") Duration window,
    @DefaultValue("5s") Duration maxSilence,
    @DefaultValue("500ms") Duration maxClockAhead,
    @DefaultValue("3s") Duration slowAck,
    @DefaultValue("3") int maxSlowAcksPerHour,
    @DefaultValue("30s") Duration recoverAfter) {

  /** Returns the defaults, for tests. */
  public static FeedHealthSettings defaults() {
    return new FeedHealthSettings(
        Duration.ofMillis(1000),
        Duration.ofSeconds(10),
        Duration.ofSeconds(5),
        Duration.ofMillis(500),
        Duration.ofSeconds(3),
        3,
        Duration.ofSeconds(30));
  }
}
