package ai.tradepilot.analysis.judge.claude;

import static org.assertj.core.api.Assertions.assertThat;

import ai.tradepilot.analysis.judge.AiCallInfo;
import ai.tradepilot.analysis.judge.AiSpendHistory;
import ai.tradepilot.analysis.secondlook.SecondLookAnswer;
import ai.tradepilot.analysis.secondlook.SecondLookVerdict;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;

/** The second look's request and how its answer is read (ADR-0134). */
class ClaudeSecondLookJudgeTest {

  private static final Clock CLOCK =
      Clock.fixed(Instant.parse("2026-12-25T10:00:00Z"), ZoneOffset.UTC);
  private static final AiCallInfo CALL = new AiCallInfo("claude-opus-5-5", 3000, 150, 3500);

  private static ClaudeSecondLookJudge judge(String key, String cap) {
    ClaudeSettings s =
        new ClaudeSettings(
            key,
            "claude-opus-5-5",
            "medium",
            8000,
            Duration.ofSeconds(30),
            300,
            new BigDecimal(cap),
            new BigDecimal("4"),
            new BigDecimal("20"),
            new BigDecimal("0.05"));
    return new ClaudeSecondLookJudge(
        s, new DailyAiBudget(s, since -> AiSpendHistory.AiUsage.NONE, CLOCK), CLOCK);
  }

  @Test
  void sendsTheFactsWithTheRuleToEnterWhenUnsure() {
    var params = judge("test-key", "5").params("Price now: 3600.\n").rawParams();

    assertThat(params.system().orElseThrow().asString()).contains("When you are unsure, enter.");
    assertThat(params.maxTokens()).isEqualTo(ClaudeSecondLookJudge.MAX_TOKENS);
    assertThat(params.messages().getFirst().content().orElseThrow().asString())
        .isEqualTo("Price now: 3600.");
  }

  @Test
  void withoutAKeyOrMoneyThereIsNoAnswer() {
    SecondLookAnswer noKey = judge("", "5").look("facts");
    SecondLookAnswer noMoney = judge("test-key", "0.01").look("facts");

    assertThat(noKey.verdict()).isEqualTo(SecondLookVerdict.NO_ANSWER);
    assertThat(noMoney.verdict()).isEqualTo(SecondLookVerdict.NO_ANSWER);
    assertThat(noMoney.reason()).contains("Daily AI budget");
    assertThat(noMoney.call()).isNull();
  }

  @Test
  void aSkipNeedsAStatedReason() {
    assertThat(verdict("Support at 3598 broke.", true)).isEqualTo(SecondLookVerdict.SKIP);
    assertThat(verdict("The level still holds.", false)).isEqualTo(SecondLookVerdict.ENTER);
    assertThat(verdict(" ", true)).isEqualTo(SecondLookVerdict.NO_ANSWER);
    assertThat(verdict("Hm.", null)).isEqualTo(SecondLookVerdict.NO_ANSWER);
  }

  private static SecondLookVerdict verdict(String finding, Boolean gone) {
    return ClaudeSecondLookJudge.toAnswer(new ClaudeSecondLook(finding, gone), CALL, BigDecimal.ONE)
        .verdict();
  }
}
