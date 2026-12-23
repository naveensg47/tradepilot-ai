package ai.tradepilot.analysis.judge.claude;

import static org.assertj.core.api.Assertions.assertThat;

import ai.tradepilot.analysis.ask.ChartAnswer;
import ai.tradepilot.analysis.ask.ChartQuestionRequest;
import ai.tradepilot.analysis.judge.AiCallInfo;
import ai.tradepilot.analysis.judge.AiSpendHistory;
import com.anthropic.models.beta.messages.BetaMessageParam;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The question's request, its answer and its price (ADR-0125). */
class ClaudeChartAnswererTest {

  private static final Clock CLOCK =
      Clock.fixed(Instant.parse("2026-12-22T10:00:00Z"), ZoneOffset.UTC);
  private static final AiCallInfo CALL = new AiCallInfo("claude-opus-5-5", 5000, 300, 2500);
  private static final ChartQuestionRequest REQUEST =
      new ChartQuestionRequest(
          "Price now: 3631.5.",
          List.of(new ChartQuestionRequest.Turn("Why sell?", "Lower highs.")),
          "And if 3640 breaks?");

  private static ClaudeSettings settings(String key, String cap) {
    return new ClaudeSettings(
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
  }

  private static DailyAiBudget budget(ClaudeSettings s) {
    return new DailyAiBudget(s, since -> AiSpendHistory.AiUsage.NONE, CLOCK);
  }

  private static ClaudeChartAnswerer answerer(String key, String cap) {
    ClaudeSettings s = settings(key, cap);
    return new ClaudeChartAnswerer(s, budget(s), CLOCK);
  }

  @Test
  void sendsTheConversationAndTheFactsOnlyWithTheNewestQuestion() {
    var params = answerer("test-key", "5").params(REQUEST).rawParams();

    assertThat(params.system().orElseThrow().asString()).contains("This box only explains");
    assertThat(params.maxTokens()).isEqualTo(ClaudeChartAnswerer.MAX_TOKENS);
    assertThat(params.messages())
        .extracting(BetaMessageParam::role)
        .containsExactly(
            BetaMessageParam.Role.USER,
            BetaMessageParam.Role.ASSISTANT,
            BetaMessageParam.Role.USER);
    assertThat(params.messages().getFirst().content().orElseThrow().asString())
        .isEqualTo("Why sell?");
    assertThat(params.messages().getLast().content().orElseThrow().asString())
        .contains("Price now: 3631.5.")
        .endsWith("The trader asks:\nAnd if 3640 breaks?");
  }

  @Test
  void withoutAKeyOrMoneyNoCallIsMade() {
    ChartAnswer noKey = answerer("", "5").answer(REQUEST);
    ChartAnswer noMoney = answerer("test-key", "0.01").answer(REQUEST);

    assertThat(noKey.unavailable()).isEqualTo("No Claude API key configured");
    assertThat(noMoney.unavailable()).contains("Daily AI budget");
    assertThat(noKey.billed()).isFalse();
    assertThat(noMoney.billed()).isFalse();
  }

  @Test
  void anAnswerIsTrimmedAndAnEmptyOneIsUnavailable() {
    ChartAnswer good =
        ClaudeChartAnswerer.toAnswer(
            new ClaudeChartAnswer(" Then I am wrong. ", " "), CALL, BigDecimal.ONE);
    ChartAnswer empty =
        ClaudeChartAnswerer.toAnswer(new ClaudeChartAnswer(" ", null), CALL, BigDecimal.ONE);

    assertThat(good.text()).isEqualTo("Then I am wrong.");
    assertThat(good.changesMind()).isNull();
    assertThat(empty.answered()).isFalse();
    assertThat(empty.billed()).isTrue();
  }

  @Test
  void aCallIsPricedByItsTokens() {
    assertThat(budget(settings("k", "5")).priceOf(CALL)).isEqualByComparingTo("0.026");
    assertThat(budget(settings("k", "5")).priceOf(null)).isZero();
  }
}
