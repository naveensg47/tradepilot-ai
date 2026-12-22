package ai.tradepilot.signal.pipeline;

import java.math.BigDecimal;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Numbers of the weekend gap prep, bound from {@code tradepilot.signal.weekend-prep.*} (ADR-0120).
 * The on/off switch is the trader's, in Settings.
 *
 * @param lead how long before the market's last close the prep starts; no new trades on that market
 *     from then on
 * @param winnerFromR a trade counts as a winner from this share of its first risk in profit (and at
 *     least its fees); below it the trade is losing or flat and is closed
 * @param keepShare share of a winner's open profit its tighter stop keeps
 */
@ConfigurationProperties("tradepilot.signal.weekend-prep")
public record WeekendPrepSettings(
    @DefaultValue("60m") Duration lead,
    @DefaultValue("0.25") BigDecimal winnerFromR,
    @DefaultValue("0.5") BigDecimal keepShare) {

  /** Validates the numbers at startup. */
  public WeekendPrepSettings {
    if (lead.isNegative() || lead.compareTo(Duration.ofHours(12)) > 0) {
      throw new IllegalArgumentException("weekend-prep.lead must be between 0 and 12 hours");
    }
    if (winnerFromR.signum() < 0
        || keepShare.signum() <= 0
        || keepShare.compareTo(BigDecimal.ONE) >= 0) {
      throw new IllegalArgumentException(
          "weekend-prep.winner-from-r must be 0 or more and keep-share between 0 and 1");
    }
  }

  /** The defaults, for tests. */
  public static WeekendPrepSettings defaults() {
    return new WeekendPrepSettings(
        Duration.ofMinutes(60), new BigDecimal("0.25"), new BigDecimal("0.5"));
  }
}
