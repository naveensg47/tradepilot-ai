package ai.tradepilot.journal.owntrades;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Writes made-up history files in the format Delta exports: newest row first, Indian times. Every
 * number here is invented.
 */
final class HistoryFiles {

  private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

  private final List<String> fills = new ArrayList<>();
  private final List<String> orders = new ArrayList<>();
  private final List<String> assets = new ArrayList<>();
  private int nextId = 1;

  /** Adds one BTCUSD fill of its own order; 1,000 contracts are 1 BTC, the fee is 1 dollar. */
  HistoryFiles fill(String time, String side, int contracts, String price) {
    return fill(time, "BTCUSD", "normal", side, contracts, price, "order-" + nextId);
  }

  /** Adds one fill. */
  HistoryFiles fill(
      String time,
      String contract,
      String type,
      String side,
      int contracts,
      String price,
      String order) {
    BigDecimal units = BigDecimal.valueOf(contracts, 3);
    fills.add(
        "%s,%s,%s,%d,%s,%s,%s,fill-%d,%s,0.0005,0,1,market_order,%s,%d,0,%s,,cleared"
            .formatted(
                time(time),
                contract,
                type,
                contracts,
                price,
                units.multiply(new BigDecimal(price)),
                units,
                nextId++,
                side,
                price,
                contracts,
                order));
    return this;
  }

  /** Adds a buy that is closed later; at 1 BTC, a dollar of price is a dollar of result. */
  HistoryFiles trade(String openedAt, String closedAt, int contracts, int entry, int exit) {
    return fill(openedAt, "buy", contracts, String.valueOf(entry))
        .fill(closedAt, "sell", contracts, String.valueOf(exit));
  }

  /** Adds a BTCUSD order; an empty stop price is an order without a trigger. */
  HistoryFiles order(String time, String side, String stopPrice, String id) {
    orders.add(
        "%s,BTCUSD,1000,%s,0/1000,,,%s,,0,,,0,market_order,cancelled,position_closed,,%s"
            .formatted(time(time), side, stopPrice, id));
    return this;
  }

  /** Adds an account line in dollars. */
  HistoryFiles asset(String time, String type, String contract, String amount, String balance) {
    assets.add(
        "%d,14,USD,%s,,%s,%s,%s,,%s"
            .formatted(nextId++, amount, balance, type, contract, time(time)));
    return this;
  }

  /** Fill History. */
  String fills() {
    return file(
        "Time,Contract,Fill Type,Filled Qty,Exec.Price,Value Notional,Value,Fill ID,Side,Fee"
            + " rate,Rebate,Fees paid,Order Type,Order Price,Order Qty,Unfilled Qty,Order"
            + " ID,Client Order ID,Status",
        fills);
  }

  /** Order History. */
  String orders() {
    return file(
        "Time,Contract,Qty,Side,Filled/Remaining,Exec.Price,Order Price,Stop Price,Order"
            + " Value,Trading Fees,Cashflow,Realised P&L,Net P&L,Order"
            + " Type,Status,Explanation,Client Order ID,Order ID",
        orders);
  }

  /** Asset History. */
  String assets() {
    return file(
        "id,Asset ID,Asset Symbol,Amount with GST,GST,Balance,Transaction"
            + " type,Contract/Fund,Reference ID,Date",
        assets);
  }

  /** The report on what was added so far; empty files are left out. */
  OwnTradesReport analyse() {
    return OwnTradesAnalyser.analyse(
        List.of(HistoryFileKind.FILLS),
        new AccountHistory(
            DeltaHistoryParser.fills(fills()),
            DeltaHistoryParser.orders(orders()),
            DeltaHistoryParser.entries(assets())));
  }

  /** A time as Delta writes it; the tests write {@code 2026-01-05 10:00:00}, in India. */
  private static String time(String text) {
    return LocalDateTime.parse(text, TIME).format(TIME) + ".000000+05:30 IST Asia/Kolkata";
  }

  /** A file with the newest row first and no line break at the end, as Delta makes it. */
  private static String file(String header, List<String> rows) {
    List<String> newestFirst = new ArrayList<>(rows);
    Collections.reverse(newestFirst);
    newestFirst.addFirst(header);
    return String.join("\n", newestFirst);
  }
}
