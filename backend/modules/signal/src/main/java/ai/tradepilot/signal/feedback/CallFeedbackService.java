package ai.tradepilot.signal.feedback;

import ai.tradepilot.signal.decision.DecisionRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.NoSuchElementException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * The trader's thumbs up or down on AI calls (ADR-0046): stores it and hands it to the AI's next
 * reads and to the nightly review. A failure to read it is logged and treated as none, so a read or
 * a review never fails because of it.
 */
@Service
public class CallFeedbackService {

  private static final Logger log = LoggerFactory.getLogger(CallFeedbackService.class);
  private static final DateTimeFormatter WHEN =
      DateTimeFormatter.ofPattern("MMM d HH:mm", Locale.ROOT).withZone(ZoneOffset.UTC);

  /** Days of feedback shown to the AI at each read. */
  static final int READ_DAYS = 7;

  /** Most feedback lines shown to the AI at each read. */
  static final int READ_LINES = 6;

  private final CallFeedbackRepository feedback;
  private final DecisionRepository decisions;
  private final Clock clock;

  /**
   * @param feedback stored feedback
   * @param decisions stored market reads, to check the read exists
   * @param clock time source
   */
  public CallFeedbackService(
      CallFeedbackRepository feedback, DecisionRepository decisions, Clock clock) {
    this.feedback = feedback;
    this.decisions = decisions;
    this.clock = clock;
  }

  /**
   * Gives or changes the feedback on one read.
   *
   * @param decisionId the read
   * @param verdict thumbs up or down
   * @param note the trader's words, or {@code null}; blank counts as none
   * @return the stored feedback
   * @throws NoSuchElementException when the read does not exist
   * @throws IllegalArgumentException when the note is too long
   */
  public CallFeedback give(long decisionId, Verdict verdict, String note) {
    String clean = note == null || note.isBlank() ? null : note.strip();
    if (clean != null && clean.length() > CallFeedback.MAX_NOTE) {
      throw new IllegalArgumentException(
          "Keep the note under " + CallFeedback.MAX_NOTE + " characters");
    }
    if (decisions.findById(decisionId).isEmpty()) {
      throw new NoSuchElementException("No AI read " + decisionId);
    }
    CallFeedback saved = feedback.save(decisionId, verdict, clean, clock.instant());
    log.info(
        "Trader feedback on read #{} ({}): {}{}",
        decisionId,
        saved.symbol(),
        verdict,
        clean == null ? "" : " - " + clean);
    return saved;
  }

  /**
   * Takes the feedback off one read.
   *
   * @param decisionId the read
   * @return {@code true} if there was feedback
   */
  public boolean remove(long decisionId) {
    boolean removed = feedback.delete(decisionId);
    log.info("Trader feedback on read #{} removed: {}", decisionId, removed);
    return removed;
  }

  /**
   * Feedback given in the last days, newest first.
   *
   * @param days 1 to 90
   * @return the feedback
   * @throws IllegalArgumentException for days outside 1 to 90
   */
  public List<CallFeedback> lastDays(int days) {
    if (days < 1 || days > 90) {
      throw new IllegalArgumentException("days must be 1 to 90");
    }
    Instant now = clock.instant();
    return feedback.changedBetween(now.minus(Duration.ofDays(days)), now.plusSeconds(1), null);
  }

  /**
   * The trader's recent feedback on one instrument, as lines for the AI's read, or an empty string.
   *
   * @param symbol instrument symbol
   * @return the lines
   */
  public String forRead(String symbol) {
    try {
      Instant now = clock.instant();
      List<CallFeedback> recent =
          feedback.changedBetween(now.minus(Duration.ofDays(READ_DAYS)), now, symbol);
      return lines(recent);
    } catch (RuntimeException e) {
      log.warn("Trader feedback on {} unavailable for the AI: {}", symbol, e.getMessage());
      return "";
    }
  }

  /**
   * Feedback given in a window, for the nightly review; empty when it cannot be read.
   *
   * @param since start, inclusive
   * @param until end, exclusive
   * @return the feedback, newest first
   */
  public List<CallFeedback> forReview(Instant since, Instant until) {
    try {
      return feedback.changedBetween(since, until, null);
    } catch (RuntimeException e) {
      log.warn("Trader feedback unavailable for the nightly review: {}", e.getMessage());
      return List.of();
    }
  }

  /**
   * Writes feedback as lines for the AI (pure, for tests).
   *
   * @param recent the feedback, newest first
   * @return the lines, or an empty string
   */
  static String lines(List<CallFeedback> recent) {
    if (recent.isEmpty()) {
      return "";
    }
    StringBuilder text =
        new StringBuilder(
            "- the trader's own feedback on your recent reads (weigh it; times UTC):\n");
    recent.stream()
        .limit(READ_LINES)
        .forEach(f -> text.append("  - ").append(f.line(WHEN.format(f.readAt()))).append('\n'));
    return text.toString();
  }
}
