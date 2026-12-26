package ai.tradepilot.backtest.aitest;

import java.util.List;

/**
 * What to test (ADR-0137).
 *
 * @param symbols markets; {@code null} or empty means all
 * @param moments how many past moments, shared between the markets; {@code null} means the smallest
 *     size
 * @param versions tags of the instructions to compare; {@code null} or empty means all
 * @param signals {@code true} to ask about past signals of the user's strategies (ADR-0142) instead
 *     of the AI's own reads; {@code null}, as in older tests, means no
 */
public record AiTestRequest(
    List<String> symbols, Integer moments, List<String> versions, Boolean signals) {

  /**
   * A test of the AI's own reads.
   *
   * @param symbols markets
   * @param moments how many past moments
   * @param versions tags of the instructions to compare
   */
  public AiTestRequest(List<String> symbols, Integer moments, List<String> versions) {
    this(symbols, moments, versions, null);
  }

  /** Returns {@code true} for a test on strategies' signals. */
  boolean asksAboutSignals() {
    return Boolean.TRUE.equals(signals);
  }
}
