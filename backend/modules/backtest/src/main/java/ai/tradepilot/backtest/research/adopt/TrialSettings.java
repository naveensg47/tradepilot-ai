package ai.tradepilot.backtest.research.adopt;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * The trial of a newly adopted strategy, under {@code tradepilot.research.trial} (ADR-0148).
 *
 * @param days how long it practises; 0 switches trials off for strategies adopted from then on
 * @param maxLossR it keeps practising while its finished practice trades lost this much or more, in
 *     R (the amount risked on one trade)
 */
@ConfigurationProperties("tradepilot.research.trial")
public record TrialSettings(@DefaultValue("3") int days, @DefaultValue("2") double maxLossR) {

  /** Validates the settings at startup. */
  public TrialSettings {
    if (days < 0 || days > 60 || !(maxLossR > 0)) {
      throw new IllegalArgumentException(
          "tradepilot.research.trial: days 0-60, max-loss-r above 0");
    }
  }

  /** Whether newly adopted strategies practise first. */
  public boolean enabled() {
    return days > 0;
  }

  /** How long a trial lasts. */
  public Duration length() {
    return Duration.ofDays(days);
  }

  /**
   * Whether a practice result is too poor to start on.
   *
   * @param totalR result of the finished practice trades, in R
   * @return {@code true} to keep practising
   */
  public boolean lostTooMuch(double totalR) {
    return totalR <= -maxLossR;
  }
}
