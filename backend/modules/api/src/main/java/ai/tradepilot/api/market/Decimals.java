package ai.tradepilot.api.market;

import java.math.BigDecimal;

/**
 * Renders decimals for JSON as plain strings (see {@link TickerView} for why prices are strings).
 */
public final class Decimals {

  private Decimals() {}

  /**
   * Renders a decimal without exponent notation.
   *
   * @param value the value, may be {@code null}
   * @return the text, or {@code null}
   */
  public static String text(BigDecimal value) {
    return value == null ? null : value.toPlainString();
  }
}
