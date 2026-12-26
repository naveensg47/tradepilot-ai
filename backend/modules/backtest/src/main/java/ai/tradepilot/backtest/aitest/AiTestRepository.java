package ai.tradepilot.backtest.aitest;

import ai.tradepilot.analysis.judge.SetupJudgement;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Stores tests of the AI on past markets, their questions, groups and scores (ADR-0137). */
public interface AiTestRepository {

  /**
   * Stores a new test in the state {@link AiTestStatus#PREPARING}.
   *
   * @param userId who starts it
   * @param request what is tested
   * @param model the model that answers
   * @param estimatedUsd expected cost
   * @param maxUsd the most it may cost
   * @param at the time
   * @return its id
   */
  long create(
      UUID userId,
      AiTestRequest request,
      String model,
      BigDecimal estimatedUsd,
      BigDecimal maxUsd,
      Instant at);

  /** The test that still has work to do, whoever started it; there is at most one. */
  Optional<AiTest> active();

  /**
   * One test.
   *
   * @param userId who started it
   * @param id its id
   * @return the test
   */
  Optional<AiTest> find(UUID userId, long id);

  /**
   * The newest tests.
   *
   * @param userId who started them
   * @param limit how many
   * @return newest first
   */
  List<AiTest> recent(UUID userId, int limit);

  /**
   * Changes what an active test says it is doing.
   *
   * @param id the test
   * @param note plain words
   */
  void note(long id, String note);

  /**
   * Stores the drawn questions and moves the test to {@link AiTestStatus#RUNNING}.
   *
   * @param id the test
   * @param questions the questions; their ids are ignored
   */
  void begin(long id, List<AiTestQuestion> questions);

  /**
   * Ends an active test; questions not sent yet are dropped.
   *
   * @param id the test
   * @param status how it ended
   * @param note why, in plain words, or {@code null}
   * @param at the time
   * @return {@code false} when it had ended already
   */
  boolean finish(long id, AiTestStatus status, String note, Instant at);

  /**
   * Questions not sent yet, in the order they should be.
   *
   * @param testId the test
   * @return all waiting questions
   */
  List<AiTestQuestion> waiting(long testId);

  /**
   * Stores a group before it is sent, so its cost counts from now on.
   *
   * @param testId the test
   * @param questions its questions
   * @param reservedUsd the most it can cost
   * @param at the time
   * @return the group's id
   */
  long openGroup(long testId, List<AiTestQuestion> questions, BigDecimal reservedUsd, Instant at);

  /**
   * Notes that the AI service took a group.
   *
   * @param groupId the group
   * @param providerId the service's id
   */
  void sent(long groupId, String providerId);

  /** Groups whose answers are not in yet, of every test, oldest first. */
  List<AiTestGroup> openGroups();

  /**
   * The questions of a group that have no answer yet.
   *
   * @param groupId the group
   * @return the questions
   */
  List<AiTestQuestion> questionsOf(long groupId);

  /**
   * Stores a scored answer.
   *
   * @param questionId the question
   * @param judgement the AI's read
   * @param score what became of it
   */
  void answered(long questionId, SetupJudgement judgement, ReadScore score);

  /**
   * Stores that a question has no usable answer.
   *
   * @param questionId the question
   * @param problem why, in plain words
   */
  void failed(long questionId, String problem);

  /**
   * Closes a group at its real cost. Questions still without an answer go back to waiting while the
   * test is active, and are dropped otherwise.
   *
   * @param groupId the group
   * @param costUsd what it cost
   * @param at the time
   */
  void closeGroup(long groupId, BigDecimal costUsd, Instant at);

  /**
   * How many groups of a test were closed without reaching the AI service.
   *
   * @param testId the test
   * @return the number
   */
  int unsentGroups(long testId);

  /**
   * All moments of a market the AI was asked about, so new tests draw others.
   *
   * @param symbol the market
   * @param model the model
   * @return the moments
   */
  List<Instant> usedMoments(String symbol, String model);

  /**
   * Moments another version of the instructions answered but none of the given ones was asked
   * about, so that new versions can be compared with old ones without asking the old ones again
   * (ADR-0141).
   *
   * @param userId whose tests
   * @param symbol the market
   * @param model the model
   * @param versions the new versions
   * @return the moments, oldest first
   */
  List<Instant> newTo(UUID userId, String symbol, String model, List<String> versions);

  /**
   * All signals of a market the AI was asked about (ADR-0142), so new tests draw others.
   *
   * @param symbol the market
   * @param model the model
   * @return their moments
   */
  List<Instant> usedSignals(String symbol, String model);

  /**
   * Stores a verdict on a strategy's signal.
   *
   * @param questionId the question
   * @param judgement the AI's verdict
   * @param score the verdict beside what the trade made
   */
  void signalAnswered(long questionId, SetupJudgement judgement, SignalScore score);

  /**
   * Every verdict of a model on signals of one user's strategies.
   *
   * @param userId the user
   * @param model the model
   * @param version tag of the instructions
   * @return the scores
   */
  List<SignalScore> signalScores(UUID userId, String model, String version);

  /**
   * Every scored answer of a model.
   *
   * @param userId who asked
   * @param model the model
   * @return the answers
   */
  List<Scoreboard.Scored> scored(UUID userId, String model);

  /**
   * Average real cost of an answer.
   *
   * @param model the model
   * @param least fewest answers needed
   * @return dollars, or empty with too few answers
   */
  Optional<BigDecimal> averageCost(String model, int least);
}
