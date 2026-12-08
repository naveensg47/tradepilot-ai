package ai.tradepilot.signal.checklist;

import java.util.List;
import java.util.stream.Collectors;

/**
 * The scored checklist of one signal: a 0-100 score and every item behind it (ADR-0020). Stored on
 * {@code signal.checklist_score} and {@code signal.checklist} (Flyway V8).
 *
 * @param score weight passed divided by weight applicable, times 100, rounded down
 * @param items every item in display order
 */
public record Checklist(int score, List<ChecklistEntry> items) {

  /** Copies the list and checks the score range. */
  public Checklist {
    if (score < 0 || score > 100) {
      throw new IllegalArgumentException("score must be 0-100, was " + score);
    }
    items = List.copyOf(items);
  }

  /**
   * Returns the one-line summary, for example {@code Score 78 · trend ✓ R:R ✓ AI ✓ volume ✓ RSI ✓
   * funding ✓ OI ✗ event ✓ news n/a}.
   */
  public String line() {
    return "Score "
        + score
        + " · "
        + items.stream()
            .map(e -> e.item().label() + " " + e.mark())
            .collect(Collectors.joining(" "));
  }
}
