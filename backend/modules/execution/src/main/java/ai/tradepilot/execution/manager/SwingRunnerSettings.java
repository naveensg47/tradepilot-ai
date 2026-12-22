package ai.tradepilot.execution.manager;

import java.math.BigDecimal;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Numbers of scalp to swing, bound from {@code tradepilot.trading.swing-runner.*} (ADR-0121). The
 * on/off switch is the trader's, in Settings.
 *
 * @param targetAtr the swing's final target lies this many 1 hour ATRs beyond the price at target 2
 *     (never nearer than the scalp's own target 3)
 */
@ConfigurationProperties("tradepilot.trading.swing-runner")
public record SwingRunnerSettings(@DefaultValue("6") BigDecimal targetAtr) {

  /** Validates the number at startup. */
  public SwingRunnerSettings {
    if (targetAtr.signum() <= 0) {
      throw new IllegalArgumentException("swing-runner.target-atr must be above 0");
    }
  }
}
