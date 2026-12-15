package ai.tradepilot.risk.quality;

import java.math.BigDecimal;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Settings for sizing by setup quality (ADR-0064), under {@code
 * tradepilot.discipline.setup-quality}.
 *
 * @param enabled {@code false} gives every trade the full per-trade risk, as before
 * @param minConviction AI conviction (1-5) an A+ setup needs at least
 * @param minScore checklist score (0-100) an A+ setup needs at least
 * @param needBigPicture {@code true} when an A+ setup also needs the 1h and 4h trends to point its
 *     way
 * @param weakerShare share of the per-trade risk a weaker setup gets, above 0 and at most 1
 */
@ConfigurationProperties("tradepilot.discipline.setup-quality")
public record SetupQualitySettings(
    @DefaultValue("true") boolean enabled,
    @DefaultValue("4") int minConviction,
    @DefaultValue("75") int minScore,
    @DefaultValue("true") boolean needBigPicture,
    @DefaultValue("0.5") BigDecimal weakerShare) {

  /** Keeps the numbers in range, so a typo can never raise risk above the setting. */
  public SetupQualitySettings {
    minConviction = Math.clamp(minConviction, 1, 5);
    minScore = Math.clamp(minScore, 0, 100);
    if (weakerShare == null
        || weakerShare.signum() <= 0
        || weakerShare.compareTo(BigDecimal.ONE) > 0) {
      weakerShare = new BigDecimal("0.5");
    }
  }

  /**
   * The defaults, for tests.
   *
   * @return settings as in application.yml
   */
  public static SetupQualitySettings defaults() {
    return new SetupQualitySettings(true, 4, 75, true, new BigDecimal("0.5"));
  }
}
