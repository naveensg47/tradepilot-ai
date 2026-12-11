package ai.tradepilot.analysis.review;

import ai.tradepilot.analysis.judge.AiCallInfo;
import java.util.List;

/**
 * What the AI wrote about one day (ADR-0042).
 *
 * @param summary two or three plain sentences on how the day went, {@code null} when unavailable
 * @param lessons three to five short, concrete lessons for the next reads; empty when unavailable
 * @param call the AI call's model and tokens, {@code null} when no call was made
 * @param unavailable why nothing was written ({@code null} when the notes are there)
 */
public record ReviewNotes(
    String summary, List<String> lessons, AiCallInfo call, String unavailable) {

  /** Copies the lessons. */
  public ReviewNotes {
    lessons = lessons == null ? List.of() : List.copyOf(lessons);
  }

  /**
   * Notes that could not be written.
   *
   * @param reason why, in words for the log and the report
   * @param call the failed call, or {@code null}
   * @return the notes
   */
  public static ReviewNotes unavailable(String reason, AiCallInfo call) {
    return new ReviewNotes(null, List.of(), call, reason);
  }

  /** Returns {@code true} when the AI wrote the notes. */
  public boolean written() {
    return unavailable == null;
  }
}
