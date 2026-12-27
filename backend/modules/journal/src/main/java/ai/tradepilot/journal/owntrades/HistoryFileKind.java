package ai.tradepilot.journal.owntrades;

import java.util.List;
import java.util.Optional;
import java.util.Set;

/** The three history files of Delta's Transaction Logs, told apart by their column names. */
public enum HistoryFileKind {
  /** Fill History: every execution. The trades are rebuilt from it, so it is always needed. */
  FILLS(
      "Fill History",
      List.of(
          "Time",
          "Contract",
          "Fill Type",
          "Filled Qty",
          "Exec.Price",
          "Value",
          "Fill ID",
          "Side",
          "Fees paid",
          "Order ID")),
  /** Order History: shows which trades had a stop-loss. */
  ORDERS("Order History", List.of("Time", "Contract", "Side", "Stop Price", "Order ID", "Status")),
  /** Asset History: account balance, funding and liquidation fees. */
  ASSETS(
      "Asset History",
      List.of(
          "Date",
          "Asset Symbol",
          "Amount with GST",
          "Balance",
          "Transaction type",
          "Contract/Fund"));

  private final String title;
  private final List<String> columns;

  HistoryFileKind(String title, List<String> columns) {
    this.title = title;
    this.columns = columns;
  }

  /** Returns the name Delta gives this file. */
  public String title() {
    return title;
  }

  /**
   * Finds the kind of file a header row belongs to.
   *
   * @param header the column names
   * @return the kind, or empty when it is none of the three
   */
  public static Optional<HistoryFileKind> of(Set<String> header) {
    for (HistoryFileKind kind : values()) {
      if (header.containsAll(kind.columns)) {
        return Optional.of(kind);
      }
    }
    return Optional.empty();
  }
}
