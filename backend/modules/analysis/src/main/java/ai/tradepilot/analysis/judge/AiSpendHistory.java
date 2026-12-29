package ai.tradepilot.analysis.judge;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * Port: AI usage already recorded, so the daily spending cap survives a restart (ADR-0025). The
 * signal module implements it from the token counts stored on each decision.
 */
public interface AiSpendHistory {

  /**
   * Returns the AI calls recorded since a moment, with their tokens.
   *
   * @param since inclusive start, for example 00:00 UTC today
   * @return the usage; zero when nothing is recorded
   */
  AiUsage usedSince(Instant since);

  /**
   * Returns the part of {@link #usedSince} answered by one model (ADR-0045), so the stronger
   * model's higher price and its share of the cap survive a restart.
   *
   * @param since inclusive start
   * @param modelPrefix the model id; dated variants of it count too
   * @return the usage; zero when nothing is recorded or the store cannot tell models apart
   */
  default AiUsage usedSinceByModel(Instant since, String modelPrefix) {
    return AiUsage.NONE;
  }

  /**
   * What tests on past markets cost since a moment (ADR-0137). Kept apart from {@link #usedSince}
   * because it is spent at another price and must not change the average cost of a live read.
   *
   * @param since inclusive start
   * @return dollars, counting groups still being answered at the most they can cost; zero when the
   *     store has no such tests
   */
  default BigDecimal pastTestDollarsSince(Instant since) {
    return BigDecimal.ZERO;
  }

  /**
   * Totals of recorded AI calls.
   *
   * @param calls calls that were billed
   * @param inputTokens prompt tokens
   * @param outputTokens answer tokens, thinking included
   */
  record AiUsage(long calls, long inputTokens, long outputTokens) {

    /** No usage. */
    public static final AiUsage NONE = new AiUsage(0, 0, 0);
  }
}
