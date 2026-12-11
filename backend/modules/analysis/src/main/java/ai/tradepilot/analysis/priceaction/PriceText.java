package ai.tradepilot.analysis.priceaction;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** Formats prices for plain text: two decimals at most, no trailing zeros. */
final class PriceText {

  /** Not instantiable. */
  private PriceText() {}

  /**
   * Formats one price.
   *
   * @param price the price
   * @return for example {@code 4210.5}
   */
  static String of(double price) {
    return BigDecimal.valueOf(price)
        .setScale(2, RoundingMode.HALF_UP)
        .stripTrailingZeros()
        .toPlainString();
  }
}
