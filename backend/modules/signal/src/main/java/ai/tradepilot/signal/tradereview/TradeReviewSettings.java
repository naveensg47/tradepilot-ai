package ai.tradepilot.signal.tradereview;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Settings of the trade reviews, bound from {@code tradepilot.trade-review.*} (ADR-0135).
 *
 * @param enabled {@code false} writes no new reviews
 * @param feedLessons show the lessons and repeating causes to the AI at every read
 * @param lookBack how old a closed trade may be and still get its review, for example after the app
 *     was off
 * @param followFor how long the price is followed after the exit
 */
@ConfigurationProperties("tradepilot.trade-review")
public record TradeReviewSettings(
    @DefaultValue("true") boolean enabled,
    @DefaultValue("true") boolean feedLessons,
    @DefaultValue("3d") Duration lookBack,
    @DefaultValue("4h") Duration followFor) {

  /** Validates the settings at startup. */
  public TradeReviewSettings {
    if (lookBack.compareTo(Duration.ofHours(1)) < 0
        || lookBack.compareTo(Duration.ofDays(30)) > 0) {
      throw new IllegalArgumentException("trade-review.look-back must be 1h to 30d");
    }
    if (followFor.compareTo(Duration.ofMinutes(30)) < 0
        || followFor.compareTo(Duration.ofHours(24)) > 0) {
      throw new IllegalArgumentException("trade-review.follow-for must be 30m to 24h");
    }
  }
}
