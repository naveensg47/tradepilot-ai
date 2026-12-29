package ai.tradepilot.backtest.aitest;

import java.time.Instant;

/**
 * One question of a test: one past moment and one version of the instructions (ADR-0137). Table
 * {@code ai_test_answer}: why: each question is stored before it is sent and its scored answer
 * after, so a restart asks nothing twice and later tests add to the same score.
 *
 * @param id database id, also the key sent to the AI
 * @param testId the test
 * @param symbol the market
 * @param at the candle close asked about
 * @param version tag of the instructions
 * @param signal the strategy's signal the AI is asked about (ADR-0142), or {@code null} for its own
 *     read
 */
public record AiTestQuestion(
    long id, long testId, String symbol, Instant at, String version, PastSignal signal) {

  /**
   * A question about the AI's own read.
   *
   * @param id database id
   * @param testId the test
   * @param symbol the market
   * @param at the candle close asked about
   * @param version tag of the instructions
   */
  public AiTestQuestion(long id, long testId, String symbol, Instant at, String version) {
    this(id, testId, symbol, at, version, null);
  }
}
