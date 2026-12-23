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

  /**
   * Computes the size of a trade that a safety mode cuts (ADR-0127): the usual size times {@code
   * riskPct / usualRiskPct}, rounded down. Taking the share from the contracts, not only from the
   * risk budget, also shrinks a trade whose usual size is set by the leverage cap. When the usual
   * size is at least one contract the cut never goes below one: a safety mode makes trades smaller,
   * it does not stop them (ADR-0110).
   *
   * @param entry planned entry price
   * @param stop stop-loss price
   * @param contractValue underlying quantity of one contract
   * @param equity account equity in quote currency
   * @param riskPct percent of equity to risk after the cut
   * @param usualRiskPct percent of equity without the cut, at least {@code riskPct}
   * @param maxLeverage largest allowed notional as a multiple of the free margin
   * @param freeMargin balance free to back this trade
   * @param costPoints fees and slippage in price points; {@code null} or zero for none
   * @return the usual size and the size to trade; equal when there is no cut
   */
  public CutSize sizeWithCut(
      BigDecimal entry,
      BigDecimal stop,
      BigDecimal contractValue,
      BigDecimal equity,
      BigDecimal riskPct,
      BigDecimal usualRiskPct,
      BigDecimal maxLeverage,
      BigDecimal freeMargin,
      BigDecimal costPoints) {
    requirePositive(riskPct, "riskPct");
    PositionSize usual =
        size(entry, stop, contractValue, equity, usualRiskPct, maxLeverage, freeMargin, costPoints);
    if (riskPct.compareTo(usualRiskPct) >= 0 || usual.contracts() == 0) {
      return new CutSize(usual, usual);
    }
    long contracts =
        Math.max(
            1,
            BigDecimal.valueOf(usual.contracts())
                .multiply(riskPct)
                .divide(usualRiskPct, 0, RoundingMode.DOWN)
                .longValueExact());
    BigDecimal costs = costPoints == null ? BigDecimal.ZERO : costPoints;
    BigDecimal riskPerContract = entry.subtract(stop).abs().add(costs).multiply(contractValue);
    BigDecimal count = BigDecimal.valueOf(contracts);
    BigDecimal notional = contractValue.multiply(entry).multiply(count);
    return new CutSize(
        usual,
        new PositionSize(
            contracts,
            riskPerContract.multiply(count).setScale(2, RoundingMode.HALF_UP),
            notional.setScale(2, RoundingMode.HALF_UP),
            notional.divide(equity, 2, RoundingMode.HALF_UP),
            usual.cappedByLeverage()));
  }

  /**
   * A size before and after a safety mode's cut.
   *
   * @param usual the size with no safety mode on
   * @param traded the size to trade
   */
  public record CutSize(PositionSize usual, PositionSize traded) {}

  /** Rejects null, zero and negative values. */
  private static void requirePositive(BigDecimal value, String name) {
    if (value == null || value.signum() <= 0) {
      throw new IllegalArgumentException(name + " must be positive");
    }
  }
}
