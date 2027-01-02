package ai.tradepilot.signal.hours;

import java.math.BigDecimal;
import java.time.LocalDate;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Settings under {@code tradepilot.hour-trades} (ADR-0209). The rules' own numbers are constants of
 * {@link HourRule}.
 *
 * @param enabled the starting state of the gold rule's switch, until the trader or the rule changes
 *     it
 * @param countedFrom first New York day whose practice trades count; the rules were chosen on
 *     earlier prices
 * @param parkAtR the gold rule parks itself once it has lost this many times what a trade risks
 * @param reviewAfter practice trades after which a rule's results are worth a decision
 */
@ConfigurationProperties("tradepilot.hour-trades")
public record HourTradeSettings(
    boolean enabled, LocalDate countedFrom, BigDecimal parkAtR, int reviewAfter) {

  /** Applies the defaults to anything missing and rejects impossible values. */
  public HourTradeSettings {
    countedFrom = countedFrom == null ? LocalDate.of(2027, 1, 4) : countedFrom;
    parkAtR = parkAtR == null ? new BigDecimal("3") : parkAtR;
    reviewAfter = reviewAfter == 0 ? 30 : reviewAfter;
    if (parkAtR.signum() <= 0 || reviewAfter < 1) {
      throw new IllegalArgumentException(
          "tradepilot.hour-trades needs positive park-at-r and review-after");
    }
  }
}
