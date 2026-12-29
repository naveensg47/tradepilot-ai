package ai.tradepilot.signal.newsmove;

import java.math.BigDecimal;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Settings under {@code tradepilot.news-move} (ADR-0168). The rule's own numbers are constants of
 * {@link NewsMoveRule}.
 *
 * @param enabled the starting state of the switch, until the trader or the rule itself changes it
 * @param symbol the market traded; the rule lost money on bitcoin
 * @param parkAtR it parks itself once it has lost this many times what a trade risks
 * @param reviewAfter closed trades after which the trader decides whether to keep it
 */
@ConfigurationProperties("tradepilot.news-move")
public record NewsMoveSettings(
    boolean enabled, String symbol, BigDecimal parkAtR, int reviewAfter) {

  /** Applies the defaults to anything missing and rejects impossible values. */
  public NewsMoveSettings {
    symbol = symbol == null || symbol.isBlank() ? "XAUTUSD" : symbol;
    parkAtR = parkAtR == null ? new BigDecimal("3") : parkAtR;
    reviewAfter = reviewAfter == 0 ? 10 : reviewAfter;
    if (parkAtR.signum() <= 0 || reviewAfter < 1) {
      throw new IllegalArgumentException(
          "tradepilot.news-move needs positive park-at-r and review-after");
    }
  }
}
