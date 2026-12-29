package ai.tradepilot.reconciliation;

import ai.tradepilot.common.domain.ExchangeOrder;
import ai.tradepilot.common.domain.OrderFill;
import ai.tradepilot.common.domain.OrderSide;
import ai.tradepilot.execution.trade.ManagedTrade;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Works out a closed trade's true result from Delta's fills (ADR-0154), and says "not proven"
 * unless everything fits. It follows the position from the entry until it is flat again: the
 * entry's own fills must add up to the trade, the fills on the other side must close exactly that,
 * and nothing else may have traded in between. Prices must agree with Delta's orders too, so a
 * misread field can never pass for a result.
 *
 * <p>Fees come from the orders, as they do when a trade closes.
 */
final class FillAudit {

  /** How far two average prices may differ and still be the same: 0.01%, room for rounding. */
  private static final BigDecimal SAME_PRICE = new BigDecimal("0.0001");

  private FillAudit() {}

  /**
   * What the fills say about a trade.
   *
   * @param proven whether the numbers below are certain
   * @param problem why not, {@code null} when proven
   * @param exitPrice average exit price
   * @param fees fees of entry and exit
   * @param pnl result after fees
   * @param lastExit the order that closed the position
   */
  record Finding(
      boolean proven,
      String problem,
      BigDecimal exitPrice,
      BigDecimal fees,
      BigDecimal pnl,
      ExchangeOrder lastExit) {

    /** A finding that leaves the trade alone. */
    private static Finding notProven(String why) {
      return new Finding(false, why, null, null, null, null);
    }
  }

  /**
   * Checks one trade.
   *
   * @param trade a closed trade
   * @param fills every fill of its instrument from its entry until its close
   * @param orders every finished order of its instrument in the same time
   * @return the true result, or why it cannot be proven
   */
  static Finding audit(ManagedTrade trade, List<OrderFill> fills, List<ExchangeOrder> orders) {
    if (trade.exchangeOrderId() == null
        || trade.entryPrice() == null
        || trade.contractValue() == null
        || trade.pnl() == null
        || trade.filledContracts() <= 0) {
      return Finding.notProven("the trade itself is incomplete");
    }
    if (fills.stream().anyMatch(f -> f.at() == null || f.price() == null || f.size() <= 0)) {
      return Finding.notProven("a fill has no time, price or size");
    }
    Map<Long, ExchangeOrder> byId =
        orders.stream()
            .collect(
                Collectors.toMap(ExchangeOrder::exchangeOrderId, Function.identity(), (a, b) -> a));
    long entryId = trade.exchangeOrderId();
    OrderSide exitSide = trade.direction().exitSide();
    List<OrderFill> inOrder =
        fills.stream()
            .filter(f -> f.symbol() == null || f.symbol().equals(trade.symbol()))
            // At the very same moment the entry comes first; the order is otherwise kept.
            .sorted(Comparator.comparing(OrderFill::at).thenComparing(f -> f.orderId() != entryId))
            .toList();

    long entered = 0;
    long held = 0;
    BigDecimal paid = BigDecimal.ZERO;
    BigDecimal got = BigDecimal.ZERO;
    Map<Long, Long> exits = new LinkedHashMap<>();
    for (OrderFill f : inOrder) {
      if (entered == 0 && f.orderId() != entryId) {
        continue; // Before this trade: the end of the one before it.
      }
      BigDecimal value = f.price().multiply(BigDecimal.valueOf(f.size()));
      if (f.orderId() == entryId) {
        entered += f.size();
        held += f.size();
        paid = paid.add(value);
      } else if (f.side() == exitSide) {
        held -= f.size();
        got = got.add(value);
        exits.merge(f.orderId(), f.size(), Long::sum);
        if (held < 0) {
          return Finding.notProven("more contracts were closed than the trade held");
        }
      } else {
        return Finding.notProven("another order added to the position");
      }
      if (held == 0 && entered == trade.filledContracts()) {
        break; // Flat: whatever comes later belongs to the next trade.
      }
    }
    if (entered != trade.filledContracts() || held != 0) {
      return Finding.notProven(
          "Delta's fills show %d contracts in and %d out, the trade has %d"
              .formatted(entered, entered - held, trade.filledContracts()));
    }

    BigDecimal size = BigDecimal.valueOf(entered);
    if (!same(paid.divide(size, 8, RoundingMode.HALF_UP), trade.entryPrice())) {
      return Finding.notProven("the entry price differs from the fills");
    }
    ExchangeOrder entry = byId.get(entryId);
    if (entry == null || entry.commission() == null) {
      return Finding.notProven("the entry's fee is not in Delta's orders");
    }
    BigDecimal fees = entry.commission();
    ExchangeOrder last = null;
    for (long id : exits.keySet()) {
      last = byId.get(id);
      if (last == null || last.commission() == null || last.averageFillPrice() == null) {
        return Finding.notProven("a closing order is not in Delta's orders");
      }
      if (!same(average(inOrder, id), last.averageFillPrice())) {
        return Finding.notProven("a closing order's price differs from its fills");
      }
      long all = inOrder.stream().filter(f -> f.orderId() == id).mapToLong(OrderFill::size).sum();
      if (all != exits.get(id)) {
        return Finding.notProven("a closing order also closed something else");
      }
      fees = fees.add(last.commission());
    }
    BigDecimal exitPrice = got.divide(size, 8, RoundingMode.HALF_UP).stripTrailingZeros();
    BigDecimal pnl =
        exitPrice
            .subtract(trade.entryPrice())
            .multiply(BigDecimal.valueOf(trade.direction().sign()))
            .multiply(size)
            .multiply(trade.contractValue())
            .subtract(fees)
            .setScale(4, RoundingMode.HALF_UP);
    return new Finding(true, null, exitPrice, fees, pnl, Objects.requireNonNull(last));
  }

  /** Average price of one order's fills. */
  private static BigDecimal average(List<OrderFill> fills, long orderId) {
    BigDecimal value = BigDecimal.ZERO;
    long size = 0;
    for (OrderFill f : fills) {
      if (f.orderId() == orderId) {
        value = value.add(f.price().multiply(BigDecimal.valueOf(f.size())));
        size += f.size();
      }
    }
    return value.divide(BigDecimal.valueOf(size), 8, RoundingMode.HALF_UP);
  }

  /** Whether two prices are the same apart from rounding. */
  private static boolean same(BigDecimal a, BigDecimal b) {
    return a.subtract(b).abs().compareTo(b.abs().multiply(SAME_PRICE)) <= 0;
  }
}
