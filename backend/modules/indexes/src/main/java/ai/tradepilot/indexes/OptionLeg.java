package ai.tradepilot.indexes;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * One option of a paper trade.
 *
 * @param side bought or sold at the start
 * @param call whether it is a call (CE) or a put (PE)
 * @param strike strike
 * @param expiry last trading day
 * @param entry price at the start, the gap between buying and selling prices included
 * @param last newest price, or the price at the end
 */
public record OptionLeg(
    Side side, boolean call, int strike, LocalDate expiry, BigDecimal entry, BigDecimal last) {

  /** Points won so far; a sold option earns when it gets cheaper. */
  BigDecimal gain() {
    return side.gain(entry, last);
  }

  /** The same option at another price. */
  OptionLeg at(BigDecimal price) {
    return new OptionLeg(side, call, strike, expiry, entry, price);
  }

  /** What the option is worth at expiry for an index price. */
  double atExpiry(double index) {
    return Math.max(0, (call ? 1 : -1) * (index - strike));
  }
}
