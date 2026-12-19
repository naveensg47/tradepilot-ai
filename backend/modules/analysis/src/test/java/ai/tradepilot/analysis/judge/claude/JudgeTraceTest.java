package ai.tradepilot.analysis.judge.claude;

import static org.assertj.core.api.Assertions.assertThat;

import ai.tradepilot.analysis.judge.JudgeResult;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class JudgeTraceTest {
  @Test
  void recordsOnlyAttemptMetadataAndPreservesEachResult() {
    var request = ClaudeSetupJudgeTest.request().withMarketInputs("sensitive market notes");
    var trace = new JudgeTrace();
    var failure = new JudgeResult.Unavailable("AI_RATE_LIMITED", "sensitive failure", null);
    var answer = new JudgeResult.Judged(null, null);
    var count = new AtomicInteger();
    assertThat(
            trace.attempt(
                true,
                () -> {
                  count.incrementAndGet();
                  return failure;
                }))
        .isSameAs(failure);
    assertThat(
            trace.attempt(
                false,
                () -> {
                  count.incrementAndGet();
                  return answer;
                }))
        .isSameAs(answer);
    assertThat(count.get()).isEqualTo(2);
    assertThat(trace.summary(request, answer))
        .contains(
            "symbol=BTCUSD",
            "frame=1h",
            "strong=AI_RATE_LIMITED",
            "standard=JUDGED",
            "outcome=JUDGED")
        .doesNotContain("sensitive");
  }

  @Test
  void budgetRefusalCanOccurAfterStrongFailureWithoutFallback() {
    var trace = new JudgeTrace();
    trace.attempt(true, () -> new JudgeResult.Unavailable("AI_INVALID_OUTPUT", "invalid", null));
    assertThat(
            trace.summary(
                ClaudeSetupJudgeTest.request(),
                new JudgeResult.Unavailable("AI_BUDGET_EXHAUSTED", "budget", null)))
        .contains("strong=AI_INVALID_OUTPUT", "standard=NONE", "outcome=AI_BUDGET_EXHAUSTED");
  }

  @Test
  void redactsUnknownFailureCodesAndSeparatesInvocations() {
    var request = ClaudeSetupJudgeTest.request();
    var unknown = new JudgeResult.Unavailable("private detail", "sensitive", null);
    String first = new JudgeTrace().summary(request, unknown);
    assertThat(first)
        .contains("outcome=OTHER", "strong=NONE", "standard=NONE")
        .doesNotContain("private", "sensitive");
    assertThat(new JudgeTrace().summary(request, unknown).split(" ")[1])
        .isNotEqualTo(first.split(" ")[1]);
  }
}
