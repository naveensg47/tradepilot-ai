package ai.tradepilot.risk.sizing;

import java.math.BigDecimal;
import java.math.RoundingMode;
import org.springframework.stereotype.Component;

/**
 * Fixed-fractional position sizing: risk the same small share of equity on every trade, whatever
 * the setup or the mood (ADR-0014: the AI never sets size).
 *
 * <pre>
 *   contracts = floor( equity × risk% ÷ (|entry − stop| × contract value) )
 * </pre>
 *
 * then capped so that {@code contracts × contract value × entry ≤ equity × max leverage}. Sizes
 * always round down, so the real risk is never above the budget.
 */
@Component
public class PositionSizer {

  private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

  /**
   * Computes the size of one trade.
   *
   * @param entry planned entry price
   * @param stop stop-loss price
   * @param contractValue underlying quantity of one contract (for example 0.001 BTC)
   * @param equity account equity in quote currency
   * @param riskPct percent of equity to risk, for example 0.5
   * @param maxLeverage largest allowed notional as a multiple of equity
   * @return the size; zero contracts when even one contract would exceed the budget
   * @throws IllegalArgumentException for non-positive inputs or a stop equal to the entry
   */
  public PositionSize size(
      BigDecimal entry,
      BigDecimal stop,
      BigDecimal contractValue,
      BigDecimal equity,
      BigDecimal riskPct,
      BigDecimal maxLeverage) {
    requirePositive(entry, "entry");
    requirePositive(stop, "stop");
    requirePositive(contractValue, "contractValue");
    requirePositive(equity, "equity");
    requirePositive(riskPct, "riskPct");
    requirePositive(maxLeverage, "maxLeverage");
    BigDecimal riskPerContract = entry.subtract(stop).abs().multiply(contractValue);
    if (riskPerContract.signum() == 0) {
      throw new IllegalArgumentException("stop must differ from entry");
    }
    BigDecimal budget = equity.multiply(riskPct).divide(HUNDRED, 8, RoundingMode.DOWN);
    long byRisk = budget.divide(riskPerContract, 0, RoundingMode.DOWN).longValueExact();
    BigDecimal notionalPerContract = contractValue.multiply(entry);
    long byLeverage =
        equity
            .multiply(maxLeverage)
            .divide(notionalPerContract, 0, RoundingMode.DOWN)
            .longValueExact();
    long contracts = Math.min(byRisk, byLeverage);
    BigDecimal notional = notionalPerContract.multiply(BigDecimal.valueOf(contracts));
    return new PositionSize(
        contracts,
        riskPerContract.multiply(BigDecimal.valueOf(contracts)).setScale(2, RoundingMode.HALF_UP),
        notional.setScale(2, RoundingMode.HALF_UP),
        notional.divide(equity, 2, RoundingMode.HALF_UP),
        byLeverage < byRisk);
  }

  /** Rejects null, zero and negative values. */
  private static void requirePositive(BigDecimal value, String name) {
    if (value == null || value.signum() <= 0) {
      throw new IllegalArgumentException(name + " must be positive");
    }
  }
}
