package ai.tradepilot.journal.owntrades;

import java.math.BigDecimal;
import java.time.DateTimeException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.function.Function;
import java.util.function.IntFunction;

/**
 * Reads Delta's exported history files. Every refusal is an {@link IllegalArgumentException} whose
 * message the trader can act on.
 */
final class DeltaHistoryParser {

  /** Most rows in one file; far more than 90 days of trading by hand. */
  static final int MAX_ROWS = 50_000;

  private DeltaHistoryParser() {}

  /**
   * Tells which of the three files a text is.
   *
   * @param content the file
   * @return its kind
   */
  static HistoryFileKind kindOf(String content) {
    int end = content.indexOf('\n');
    CsvTable header = new CsvTable(end < 0 ? content : content.substring(0, end));
    return HistoryFileKind.of(header.header())
        .orElseThrow(() ->
            new IllegalArgumentException(
                "This is not a history file from Delta. Download Fill History, Order History"
                    + " or Asset History from Transaction Logs as CSV and upload it"
                    + " unchanged."));
  }

  /** Reads Fill History, oldest first. */
  static List<AccountHistory.Fill> fills(String content) {
    return read(
        content,
        HistoryFileKind.FILLS,
        csv ->
            row ->
                new AccountHistory.Fill(
                    time(csv.get(row, "Time")),
                    csv.get(row, "Contract"),
                    buy(csv.get(row, "Side")),
                    csv.get(row, "Fill Type").toLowerCase(Locale.ROOT).contains("liquid"),
                    positive(csv.get(row, "Filled Qty")),
                    positive(csv.get(row, "Exec.Price")),
                    positive(csv.get(row, "Value")),
                    amount(csv.get(row, "Fees paid")),
                    csv.get(row, "Order ID")),
        AccountHistory.Fill::at);
  }

  /** Reads Order History, oldest first. */
  static List<AccountHistory.Order> orders(String content) {
    return read(
        content,
        HistoryFileKind.ORDERS,
        csv ->
            row -> {
              String stop = csv.get(row, "Stop Price");
              return new AccountHistory.Order(
                  time(csv.get(row, "Time")),
                  csv.get(row, "Contract"),
                  buy(csv.get(row, "Side")),
                  stop.isEmpty() || amount(stop).signum() == 0 ? null : amount(stop),
                  csv.get(row, "Order ID"));
            },
        AccountHistory.Order::at);
  }

  /** Reads Asset History, oldest first. */
  static List<AccountHistory.Entry> entries(String content) {
    return read(
        content,
        HistoryFileKind.ASSETS,
        csv ->
            row ->
                new AccountHistory.Entry(
                    time(csv.get(row, "Date")),
                    csv.get(row, "Asset Symbol"),
                    csv.get(row, "Transaction type"),
                    csv.get(row, "Contract/Fund"),
                    amount(csv.get(row, "Amount with GST")),
                    amount(csv.get(row, "Balance"))),
        AccountHistory.Entry::at);
  }

  /**
   * Reads all rows, oldest first. Delta lists the newest first, so the rows are turned round before
   * the stable sort: rows with the same time then stay in the order they happened.
   */
  private static <T> List<T> read(
      String content,
      HistoryFileKind kind,
      Function<CsvTable, IntFunction<T>> mapper,
      Function<T, Instant> at) {
    CsvTable csv = new CsvTable(content);
    if (csv.size() > MAX_ROWS) {
      throw new IllegalArgumentException(
          kind.title() + " has more than " + MAX_ROWS + " rows. Download a shorter period.");
    }
    IntFunction<T> toRow = mapper.apply(csv);
    List<T> rows = new ArrayList<>(csv.size());
    for (int row = 0; row < csv.size(); row++) {
      try {
        rows.add(toRow.apply(row));
      } catch (DateTimeException | IllegalArgumentException e) {
        // Row 1 is the header. The value itself stays out of the message: it is private data.
        throw new IllegalArgumentException(
            kind.title()
                + " could not be read at line "
                + (row + 2)
                + ". Upload the file as Delta made it: a spreadsheet program can change dates and"
                + " numbers when it saves.",
            e);
      }
    }
    Collections.reverse(rows);
    rows.sort(Comparator.comparing(at));
    return rows;
  }

  /** Reads {@code 2026-12-20 18:40:27.684853+05:30 IST Asia/Kolkata}. */
  private static Instant time(String text) {
    String[] parts = text.split(" ");
    if (parts.length < 2) {
      throw new IllegalArgumentException("Not a time");
    }
    return OffsetDateTime.parse(parts[0] + "T" + parts[1]).toInstant();
  }

  /**
   * Reads a side; anything but buy or sell is refused, because a wrong side turns results round.
   */
  private static boolean buy(String side) {
    return switch (side.toLowerCase(Locale.ROOT)) {
      case "buy" -> true;
      case "sell" -> false;
      default -> throw new IllegalArgumentException("Not a side");
    };
  }

  /** Reads a number; an empty value is zero. */
  private static BigDecimal amount(String text) {
    return text.isEmpty() ? BigDecimal.ZERO : new BigDecimal(text);
  }

  /** Reads a number that must be above zero. */
  private static BigDecimal positive(String text) {
    BigDecimal value = amount(text);
    if (value.signum() <= 0) {
      throw new IllegalArgumentException("Not a positive number");
    }
    return value;
  }
}
