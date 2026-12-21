package ai.tradepilot.execution.autopilot;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Map;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * What one trade costs beyond the stop distance (ADR-0113), bound from {@code
 * tradepilot.trading.costs.*}: fees on the way in and out, the tax on those fees, and the slippage
 * a stop usually fills with.
 *
 * <p>Why: on 2026-12-21 the six losing trades lost 1.06 to 1.78 times the planned 1.5% risk,
 * because fees and slippage came on top of the stop distance the size was worked out from. Fees
 * alone were about 30% of the planned risk. Sizing now subtracts these costs first, so a
 * stopped-out trade loses about the planned risk, and the break-even stop sits far enough past the
 * entry to pay the fees.
 *
 * @param feeTaxPct tax charged on trading fees, percent (18% GST in India)
 * @param symbols per-instrument rates; an instrument without one is sized on the stop alone
 */
@ConfigurationProperties("tradepilot.trading.costs")
public record TradingCosts(
    @DefaultValue("18") BigDecimal feeTaxPct, Map<String, SymbolCost> symbols) {

  private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);
  private static final BigDecimal TWO = BigDecimal.valueOf(2);

  /** Copies the map; a missing map means no costs. */
  public TradingCosts {
    symbols = symbols == null ? Map.of() : Map.copyOf(symbols);
    feeTaxPct = feeTaxPct == null ? BigDecimal.ZERO : feeTaxPct;
  }

  /** No costs at all: sizing on the stop distance alone, as before ADR-0113. */
  public static TradingCosts none() {
    return new TradingCosts(BigDecimal.ZERO, Map.of());
  }

  /**
   * Round-trip fees with tax, in price points: entry and exit both paid at the taker rate (an entry
   * that fills at once and a stop that fills at market both take liquidity).
   *
   * @param symbol instrument
   * @param price entry price
   * @return points, zero when the instrument has no rates
   */
  public BigDecimal feePoints(String symbol, BigDecimal price) {
    SymbolCost c = symbols.get(symbol);
    if (c == null || price == null) {
      return BigDecimal.ZERO;
    }
    BigDecimal taxFactor = BigDecimal.ONE.add(feeTaxPct.divide(HUNDRED, 8, RoundingMode.HALF_UP));
    return price
        .multiply(c.takerFeePct())
        .divide(HUNDRED, 12, RoundingMode.HALF_UP)
        .multiply(TWO)
        .multiply(taxFactor)
        .setScale(8, RoundingMode.HALF_UP);
  }

  /**
   * Everything a stopped-out trade pays beyond its stop distance, in price points: round-trip fees
   * with tax plus the usual stop slippage.
   *
   * @param symbol instrument
   * @param price entry price
   * @return points, zero when the instrument has no rates
   */
  public BigDecimal lossCostPoints(String symbol, BigDecimal price) {
    SymbolCost c = symbols.get(symbol);
    if (c == null) {
      return BigDecimal.ZERO;
    }
    return feePoints(symbol, price).add(c.stopSlipPoints());
  }

  /**
   * One instrument's rates.
   *
   * @param takerFeePct taker fee, percent of the traded value
   * @param stopSlipPoints usual slippage of a stop fill, in price points
   */
  public record SymbolCost(BigDecimal takerFeePct, BigDecimal stopSlipPoints) {

    /** Missing values count as zero. */
    public SymbolCost {
      takerFeePct = takerFeePct == null ? BigDecimal.ZERO : takerFeePct;
      stopSlipPoints = stopSlipPoints == null ? BigDecimal.ZERO : stopSlipPoints;
    }
  }
}
