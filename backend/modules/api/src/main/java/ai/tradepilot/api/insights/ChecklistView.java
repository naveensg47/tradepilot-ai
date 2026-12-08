package ai.tradepilot.api.insights;

import ai.tradepilot.signal.checklist.Checklist;
import ai.tradepilot.signal.checklist.ChecklistEntry;
import java.util.List;

/**
 * A signal's pre-trade checklist for the web UI (ADR-0020).
 *
 * @param score 0-100
 * @param line the one-line summary
 * @param items every item, in display order
 */
public record ChecklistView(int score, String line, List<ItemView> items) {

  /** Converts a checklist. */
  public static ChecklistView from(Checklist c) {
    return new ChecklistView(c.score(), c.line(), c.items().stream().map(ItemView::from).toList());
  }

  /**
   * One checklist item.
   *
   * @param item item code, for example {@code REWARD_TO_RISK}
   * @param label short name, for example {@code R:R}
   * @param weight points it is worth
   * @param status PASS, PARTIAL, FAIL or NA
   * @param detail plain-language explanation
   */
  public record ItemView(String item, String label, int weight, String status, String detail) {

    /** Converts one entry. */
    static ItemView from(ChecklistEntry e) {
      return new ItemView(
          e.item().name(), e.item().label(), e.item().weight(), e.status().name(), e.detail());
    }
  }
}
