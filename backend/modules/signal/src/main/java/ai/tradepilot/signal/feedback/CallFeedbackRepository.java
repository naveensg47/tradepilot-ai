package ai.tradepilot.signal.feedback;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/** Stores the trader's feedback on AI calls (table {@code call_feedback}, ADR-0046). */
public interface CallFeedbackRepository {

  /**
   * Gives or changes the feedback on one read.
   *
   * @param decisionId the read
   * @param verdict thumbs up or down
   * @param note the trader's words, or {@code null}
   * @param at now
   * @return the stored feedback
   */
  CallFeedback save(long decisionId, Verdict verdict, String note, Instant at);

  /**
   * Takes the feedback off one read.
   *
   * @param decisionId the read
   * @return {@code true} if there was feedback
   */
  boolean delete(long decisionId);

  /**
   * The feedback on one read.
   *
   * @param decisionId the read
   * @return the feedback, if given
   */
  Optional<CallFeedback> find(long decisionId);

  /**
   * Feedback given or changed in a window, newest first.
   *
   * @param since start, inclusive
   * @param until end, exclusive
   * @param symbol one instrument, or {@code null} for all
   * @return the feedback
   */
  List<CallFeedback> changedBetween(Instant since, Instant until, String symbol);
}
