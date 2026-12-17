package ai.tradepilot.signal.baseline;

import java.time.Instant;
import java.util.Map;

/**
 * The AI against the code baseline over a period (R16).
 *
 * @param from start of the period
 * @param to end of the period (the report time)
 * @param closesAsked closes the AI gave a valid verdict on
 * @param stances how many closes got each stance (ENTER, WAIT, REJECT)
 * @param aiUnavailable closes where the AI was asked but gave no usable answer (never traded)
 * @param agreement how the AI's answer lined up with the code's setup
 * @param ai results of the AI's own entries (paper tracking)
 * @param code results the code's setups would have had on the same closes
 * @param latency how long the AI took
 * @param promptVersions closes per prompt version
 * @param holdBars candles each baseline setup is held at most
 * @param truncated {@code true} when the period had more closes than one report reads
 * @param assumptions plain statement of how the baseline is scored
 */
public record BaselineComparison(
    Instant from,
    Instant to,
    int closesAsked,
    Map<AiStance, Integer> stances,
    int aiUnavailable,
    Agreement agreement,
    Score ai,
    Score code,
    Latency latency,
    Map<String, Integer> promptVersions,
    int holdBars,
    boolean truncated,
    String assumptions) {

  /** Copies the maps. */
  public BaselineComparison {
    stances = Map.copyOf(stances);
    promptVersions = Map.copyOf(promptVersions);
  }

  /**
   * How the AI's answer lined up with the code's own setup on the same close.
   *
   * @param bothSameSide the AI entered on the side the code saw
   * @param oppositeSides the AI entered against the code's setup
   * @param aiOnly the AI entered where the code saw nothing
   * @param codeOnlyAiWaited the code saw a setup, the AI armed ready trades instead
   * @param codeOnlyAiRejected the code saw a setup, the AI passed
   * @param neither neither saw a trade
   */
  public record Agreement(
      int bothSameSide,
      int oppositeSides,
      int aiOnly,
      int codeOnlyAiWaited,
      int codeOnlyAiRejected,
      int neither) {}

  /**
   * Results of one side.
   *
   * @param setups setups taken or seen
   * @param scored setups with a final result
   * @param wins results above zero
   * @param losses results below zero
   * @param totalR sum of the results in R, rounded to 2 decimals
   * @param averageR mean result in R of the scored ones, 0 with none
   * @param unscored setups still open, without data, or invalid
   */
  public record Score(
      int setups, int scored, int wins, int losses, double totalR, double averageR, int unscored) {}

  /**
   * AI answer times.
   *
   * @param calls calls with a recorded time
   * @param medianMillis middle time
   * @param p90Millis nine in ten were at or below this
   * @param maxMillis slowest
   */
  public record Latency(int calls, long medianMillis, long p90Millis, long maxMillis) {}
}
