package ai.tradepilot.signal.rangetrial;

import java.math.BigDecimal;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Settings under {@code tradepilot.range-trial} (ADR-0146). The rule's own numbers are constants of
 * {@link RangeTrialRule}, because changing them starts a different, untested rule.
 *
 * @param enabled the starting state of the switch, until the trader or the trial itself changes it
 * @param symbols instruments followed
 * @param maxOpen most trial trades open at once over all instruments; 1 always leaves the other
 *     market free for the other strategies
 * @param parkAtR the trial parks itself once it has lost this many times what a trade risks
 * @param reviewAfter closed trades after which the trader decides whether to keep it
 */
@ConfigurationProperties("tradepilot.range-trial")
public record RangeTrialSettings(
    boolean enabled, List<String> symbols, int maxOpen, BigDecimal parkAtR, int reviewAfter) {

  /** Applies the defaults to anything missing and rejects impossible values. */
  public RangeTrialSettings {
    symbols = symbols == null ? List.of() : List.copyOf(symbols);
    maxOpen = maxOpen == 0 ? 1 : maxOpen;
    parkAtR = parkAtR == null ? new BigDecimal("3") : parkAtR;
    reviewAfter = reviewAfter == 0 ? 10 : reviewAfter;
    if (maxOpen < 1 || parkAtR.signum() <= 0 || reviewAfter < 1) {
      throw new IllegalArgumentException(
          "tradepilot.range-trial needs positive max-open, park-at-r and review-after");
    }
  }
}
