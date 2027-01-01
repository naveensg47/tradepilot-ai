package ai.tradepilot.indexes;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

/**
 * Zerodha's charges for index options, and the gap between buying and selling prices. Checked
 * 2027-01-01 on zerodha.com/charges; the NSE rate is used for both exchanges.
 */
final class OptionCosts {

  private static final double PER_ORDER = 20;
  private static final double TAX_ON_SERVICES = 0.18;
  private static final double TAX_ON_SALES = 0.0015;
  private static final double EXCHANGE = 0.0003553 + 0.000001;
  private static final double STAMP_ON_BUYS = 0.00003;

  /** Assumed half gap between the buying and the selling price. */
  private static final double GAP = 0.002;

  private static final double SMALLEST_GAP = 0.05;

  private OptionCosts() {}

  /** The price really paid or got for an option that is worth {@code value}. */
  static BigDecimal filled(double value, boolean buying) {
    double gap = Math.max(SMALLEST_GAP, GAP * value);
    return points(Math.max(SMALLEST_GAP, value + (buying ? gap : -gap)));
  }

  /** Index points with two decimals. */
  static BigDecimal points(double value) {
    return BigDecimal.valueOf(value).setScale(2, RoundingMode.HALF_UP);
  }

  /**
   * Charges of a whole trade, in and out.
   *
   * @param legs its options with their last price
   * @param units units in the lot
   * @param expired whether the options ran out instead of being closed by an order
   * @return rupees
   */
  static BigDecimal charges(List<OptionLeg> legs, int units, boolean expired) {
    double bought = 0;
    double sold = 0;
    double settled = 0;
    for (OptionLeg leg : legs) {
      double in = leg.entry().doubleValue() * units;
      double out = leg.last().doubleValue() * units;
      boolean buyFirst = leg.side() == Side.BUY;
      bought += buyFirst ? in : 0;
      sold += buyFirst ? 0 : in;
      if (expired) {
        // An option that runs out with a value is taxed like a sale for its owner.
        settled += buyFirst ? out : 0;
      } else {
        bought += buyFirst ? 0 : out;
        sold += buyFirst ? out : 0;
      }
    }
    double services = PER_ORDER * legs.size() * (expired ? 1 : 2) + EXCHANGE * (bought + sold);
    return points(
        services * (1 + TAX_ON_SERVICES)
            + TAX_ON_SALES * (sold + settled)
            + STAMP_ON_BUYS * bought);
  }
}
