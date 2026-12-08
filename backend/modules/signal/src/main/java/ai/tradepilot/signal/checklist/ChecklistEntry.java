package ai.tradepilot.signal.checklist;

import java.util.Objects;

/**
 * One checked item with its outcome and the number behind it, in words.
 *
 * @param item which item
 * @param status pass, partial, fail or n/a
 * @param detail short plain-language explanation, for example "R:R 2.4 (2.0 needed)"
 */
public record ChecklistEntry(ChecklistItem item, CheckStatus status, String detail) {

  /** Requires item and status. */
  public ChecklistEntry {
    Objects.requireNonNull(item, "item");
    Objects.requireNonNull(status, "status");
  }

  /** Returns the symbol shown in the one-line score: ✓, ½, ✗ or n/a. */
  public String mark() {
    return switch (status) {
      case PASS -> "✓";
      case PARTIAL -> "½";
      case FAIL -> "✗";
      case NA -> "n/a";
    };
  }
}
