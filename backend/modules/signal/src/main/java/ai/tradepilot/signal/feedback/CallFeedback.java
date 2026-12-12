package ai.tradepilot.signal.feedback;

import java.time.Instant;
import java.util.Objects;

/**
 * The trader's feedback on one AI market read, with what that read was, so the AI can be told
 * plainly which call the feedback is about.
 *
 * <p><b>Table {@code call_feedback}</b> (Flyway V27). Why it exists: the trader can judge a call
 * better than the scorecard alone (a lucky win, a sound loss, a missed level). One row per market
 * read: a thumbs up or down and a short note, read by the AI at its next reads and by the nightly
 * review. Changing the feedback overwrites the row.
 *
 * @param decisionId the market read ({@code analysis_run} id)
 * @param symbol its instrument
 * @param readAt when the read was made
 * @param outcome SIGNAL (a call) or SKIPPED (no trade)
 * @param direction LONG or SHORT for a call, {@code null} for no trade
 * @param setupType the setup of a call, {@code null} for no trade
 * @param verdict thumbs up or down
 * @param note the trader's words, or {@code null}
 * @param createdAt first given
 * @param updatedAt last changed
 */
public record CallFeedback(
    long decisionId,
    String symbol,
    Instant readAt,
    String outcome,
    String direction,
    String setupType,
    Verdict verdict,
    String note,
    Instant createdAt,
    Instant updatedAt) {

  /** Longest note kept, in characters. */
  public static final int MAX_NOTE = 500;

  /** Checks the required fields. */
  public CallFeedback {
    Objects.requireNonNull(verdict, "verdict");
    Objects.requireNonNull(updatedAt, "updatedAt");
  }

  /**
   * One line for the AI, for example {@code "Dec 11 14:15 LONG BREAKOUT: thumbs down - entered into
   * resistance"}.
   *
   * @param when the read time, already formatted
   * @return the line
   */
  public String line(String when) {
    String what =
        direction == null
            ? "no-trade read"
            : direction + (setupType == null ? "" : " " + setupType);
    String thumbs = verdict == Verdict.GOOD ? "thumbs up" : "thumbs down";
    String text = "%s %s %s: %s".formatted(when, symbol, what, thumbs);
    return note == null || note.isBlank() ? text : text + " - " + note.strip();
  }
}
