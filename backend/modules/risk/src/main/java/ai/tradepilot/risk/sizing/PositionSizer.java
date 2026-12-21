package ai.tradepilot.risk.sizing;

import java.math.BigDecimal;
import java.math.RoundingMode;
import org.springframework.stereotype.Component;

/**
 * Fixed-fractional position sizing: risk the same small share of equity on every trade, whatever
 * the setup or the mood (ADR-0014: the AI never sets size).
 *
 * <pre>
 *   contracts = floor( equity × risk% ÷ ((|entry − stop| + costs) × contract value) )
 * </pre>
 *
 * <p>{@code costs} are the fees and usual stop slippage in price points (ADR-0113): they are paid
 * on top of the stop distance, so counting them keeps a stopped-out trade's loss near the budget.
 *
 * <p>then capped so that {@code contracts × contract value × entry ≤ equity × max leverage}. Sizes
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
    return size(entry, stop, contractValue, equity, riskPct, maxLeverage, equity);
  }

  /**
   * Computes the size of one trade when only part of the balance is free to back it as margin
   * (ADR-0053): risk is still a share of the whole balance, but the leverage cap is applied to the
   * free margin, so the order fits next to the positions already open.
   *
   * @param entry planned entry price
   * @param stop stop-loss price
   * @param contractValue underlying quantity of one contract (for example 0.001 BTC)
   * @param equity account equity in quote currency
   * @param riskPct percent of equity to risk, for example 0.5
   * @param maxLeverage largest allowed notional as a multiple of the free margin
   * @param freeMargin balance free to back this trade; zero or less gives zero contracts
   * @return the size; zero contracts when even one contract would exceed the budget
   * @throws IllegalArgumentException for non-positive inputs or a stop equal to the entry
   */
  public PositionSize size(
      BigDecimal entry,
      BigDecimal stop,
      BigDecimal contractValue,
      BigDecimal equity,
      BigDecimal riskPct,
      BigDecimal maxLeverage,
      BigDecimal freeMargin) {
    return size(entry, stop, contractValue, equity, riskPct, maxLeverage, freeMargin, null);
  }

  /**
   * Computes the size of one trade, counting the costs a stopped-out trade pays beyond its stop
   * (ADR-0113): fees in and out with tax, and the usual stop slippage. The reported risk includes
   * them.
   *
   * @param entry planned entry price
   * @param stop stop-loss price
   * @param contractValue underlying quantity of one contract (for example 0.001 BTC)
   * @param equity account equity in quote currency
   * @param riskPct percent of equity to risk, for example 0.5
   * @param maxLeverage largest allowed notional as a multiple of the free margin
   * @param freeMargin balance free to back this trade; zero or less gives zero contracts
   * @param costPoints fees and slippage in price points; {@code null} or zero for none
   * @return the size; zero contracts when even one contract would exceed the budget
   * @throws IllegalArgumentException for non-positive inputs, negative costs or a stop equal to the
   *     entry
   */
  public PositionSize size(
      BigDecimal entry,
      BigDecimal stop,
      BigDecimal contractValue,
      BigDecimal equity,
      BigDecimal riskPct,
      BigDecimal maxLeverage,
      BigDecimal freeMargin,
      BigDecimal costPoints) {
    requirePositive(entry, "entry");
    requirePositive(stop, "stop");
    requirePositive(contractValue, "contractValue");
    requirePositive(equity, "equity");
    requirePositive(riskPct, "riskPct");
    requirePositive(maxLeverage, "maxLeverage");
    if (freeMargin == null) {
      throw new IllegalArgumentException("freeMargin is required");
    }
    if (costPoints != null && costPoints.signum() < 0) {
      throw new IllegalArgumentException("costPoints must not be negative");
    }
    BigDecimal distance = entry.subtract(stop).abs();
    if (distance.signum() == 0) {
      throw new IllegalArgumentException("stop must differ from entry");
    }
    BigDecimal costs = costPoints == null ? BigDecimal.ZERO : costPoints;
    BigDecimal riskPerContract = distance.add(costs).multiply(contractValue);
    BigDecimal budget = equity.multiply(riskPct).divide(HUNDRED, 8, RoundingMode.DOWN);
    long byRisk = budget.divide(riskPerContract, 0, RoundingMode.DOWN).longValueExact();
    BigDecimal notionalPerContract = contractValue.multiply(entry);
    long byLeverage =
        freeMargin.signum() <= 0
            ? 0
            : freeMargin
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
