package ai.tradepilot.journal.owntrades;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/**
 * What the uploaded files say, oldest row first.
 *
 * @param fills executions from Fill History
 * @param orders orders from Order History; empty when that file was not uploaded
 * @param entries account lines from Asset History; empty when that file was not uploaded
 */
public record AccountHistory(List<Fill> fills, List<Order> orders, List<Entry> entries) {

  /** Copies the lists, so the history cannot change while it is analysed. */
  public AccountHistory {
    fills = List.copyOf(fills);
    orders = List.copyOf(orders);
    entries = List.copyOf(entries);
  }

  /**
   * One execution.
   *
   * @param at when it happened
   * @param contract for example {@code BTCUSD}
   * @param buy whether it bought
   * @param liquidation whether Delta closed the position by force
   * @param contracts number of contracts, always positive
   * @param price execution price
   * @param units size in the underlying asset (contracts times contract size)
   * @param fee fee paid, GST included
   * @param orderId the order it belongs to
   */
  public record Fill(
      Instant at,
      String contract,
      boolean buy,
      boolean liquidation,
      BigDecimal contracts,
      BigDecimal price,
      BigDecimal units,
      BigDecimal fee,
      String orderId) {}

  /**
   * One order.
   *
   * @param at last change of the order: when it filled or was cancelled
   * @param contract the market
   * @param buy whether it was a buy order
   * @param stopPrice trigger price, or {@code null} for an order without one
   * @param orderId its id
   */
  public record Order(
      Instant at, String contract, boolean buy, BigDecimal stopPrice, String orderId) {}

  /**
   * One line of the account.
   *
   * @param at when
   * @param asset currency of the amount
   * @param type Delta's name for it, for example {@code cashflow} or {@code funding}
   * @param contract the market, or an empty text
   * @param amount money in (positive) or out
   * @param balance balance of that currency afterwards
   */
  public record Entry(
      Instant at,
      String asset,
      String type,
      String contract,
      BigDecimal amount,
      BigDecimal balance) {}
}
