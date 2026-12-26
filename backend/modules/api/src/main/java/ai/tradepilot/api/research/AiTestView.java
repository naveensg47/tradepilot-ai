package ai.tradepilot.api.research;

import ai.tradepilot.backtest.aitest.AiTest;
import ai.tradepilot.backtest.aitest.AiTestRequest;
import ai.tradepilot.backtest.aitest.AiTestStatus;
import java.math.BigDecimal;
import java.time.Instant;

/**
 * A test of the AI on past markets as the screen sees it (ADR-0137).
 *
 * @param id database id
 * @param status where it stands
 * @param active whether it still has work to do
 * @param request what is tested
 * @param note what it is doing or how it ended, in plain words, or {@code null}
 * @param estimatedUsd expected cost
 * @param maxUsd the most it may cost
 * @param spentUsd cost so far, open questions at the most they can cost
 * @param questions all questions
 * @param answered scored answers
 * @param failed questions without a usable answer
 * @param startedAt start
 * @param finishedAt end, or {@code null}
 */
public record AiTestView(
    long id,
    AiTestStatus status,
    boolean active,
    AiTestRequest request,
    String note,
    BigDecimal estimatedUsd,
    BigDecimal maxUsd,
    BigDecimal spentUsd,
    int questions,
    int answered,
    int failed,
    Instant startedAt,
    Instant finishedAt) {

  /**
   * Leaves out who started it.
   *
   * @param t the stored test
   * @return the view
   */
  static AiTestView from(AiTest t) {
    return new AiTestView(
        t.id(),
        t.status(),
        t.status().active(),
        t.request(),
        t.note(),
        t.estimatedUsd(),
        t.maxUsd(),
        t.spentUsd(),
        t.questions(),
        t.answered(),
        t.failed(),
        t.startedAt(),
        t.finishedAt());
  }
}
