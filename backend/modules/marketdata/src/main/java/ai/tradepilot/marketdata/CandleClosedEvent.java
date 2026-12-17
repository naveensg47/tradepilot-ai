package ai.tradepilot.marketdata;

import ai.tradepilot.common.domain.Candle;
import java.time.Duration;
import java.time.Instant;

/**
 * Published once per instrument and timeframe when a new candle has closed and been stored. It is
 * the trigger for the analysis pipeline (TDD section 5) and becomes the {@code candle-closed} Kafka
 * topic if modules are split into services.
 *
 * <p>A close seen long after the candle ended (after a restart, an outage or a slow exchange) is
 * marked {@code late} (R08, ADR-0081). Recipients still keep its data, for example for the trailing
 * stop, but start no new AI read, ready trade or re-entry from it, because its prices are old.
 * Historical backfill is never announced at all.
 *
 * @param candle the closed candle
 * @param detectedAt when the platform noticed the close
 * @param late {@code true} when {@code detectedAt} is more than {@code
 *     tradepilot.marketdata.late-close-after} after the candle's close time
 */
public record CandleClosedEvent(Candle candle, Instant detectedAt, boolean late) {

  /**
   * A close seen in time (not late), as every close was announced before R08.
   *
   * @param candle the closed candle
   * @param detectedAt when the platform noticed the close
   */
  public CandleClosedEvent(Candle candle, Instant detectedAt) {
    this(candle, detectedAt, false);
  }

  /**
   * Builds the event and decides whether it is late.
   *
   * @param candle the closed candle
   * @param detectedAt when the platform noticed the close
   * @param lateAfter how long after the close a sighting still counts as in time
   * @return the event, marked late when it was seen after {@code lateAfter}
   */
  public static CandleClosedEvent seen(Candle candle, Instant detectedAt, Duration lateAfter) {
    return new CandleClosedEvent(
        candle, detectedAt, lag(candle, detectedAt).compareTo(lateAfter) > 0);
  }

  /**
   * How long after the candle's close it was seen (negative if the clock is behind).
   *
   * @return the delay
   */
  public Duration lag() {
    return lag(candle, detectedAt);
  }

  /** The delay between a candle's close and a sighting of it. */
  private static Duration lag(Candle candle, Instant detectedAt) {
    return Duration.between(candle.openTime().plus(candle.timeframe().duration()), detectedAt);
  }
}
