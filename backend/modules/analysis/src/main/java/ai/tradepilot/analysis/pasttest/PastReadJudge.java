package ai.tradepilot.analysis.pasttest;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

/**
 * Port: asks the AI about past moments in groups, away from live trading (ADR-0137). Groups are
 * answered within minutes to a day at half the usual price, so sending and collecting are separate
 * calls.
 */
public interface PastReadJudge {

  /** How far ahead the AI's up-or-down forecast looks, in hours. */
  int FORECAST_HOURS = 4;

  /** Returns {@code true} when an AI key is configured. */
  boolean enabled();

  /** The model that answers, the same one the usual live reads use. */
  String model();

  /** The versions of the instructions that can be tested; the live one is first. */
  List<InstructionVersion> versions();

  /**
   * The instructions a strategy's signal is confirmed or rejected with (ADR-0142). Not one of
   * {@link #versions}, because the question is another one.
   */
  InstructionVersion signalVersion();

  /**
   * The instructions for trading a past day of a stock index (ADR-0200). Not one of {@link
   * #versions}, because no live read uses them.
   */
  InstructionVersion indexDayVersion();

  /**
   * The most one question can cost: a cautious count of its text plus the longest answer allowed.
   *
   * @param tag the version of the instructions
   * @param question the question
   * @return dollars
   */
  BigDecimal worstCost(String tag, PastQuestion question);

  /**
   * Sends a group of questions, all with the same version of the instructions.
   *
   * @param tag the version of the instructions
   * @param questions the questions; keys must differ
   * @return the group's id, to collect the answers with
   * @throws PastReadException when the group could not be sent
   */
  String send(String tag, List<PastQuestion> questions);

  /**
   * Fetches a group's answers.
   *
   * @param groupId the id from {@link #send}
   * @return one answer per question, or empty while the group is still being answered
   * @throws PastReadException when the answers could not be fetched
   */
  Optional<List<PastAnswer>> collect(String groupId);

  /**
   * Asks to stop a group; questions not answered yet are not billed. {@link #collect} still has to
   * be called to learn what was answered.
   *
   * @param groupId the id from {@link #send}
   */
  void cancel(String groupId);
}
