package ai.tradepilot.analysis.judge.claude;

import static org.assertj.core.api.Assertions.assertThat;

import ai.tradepilot.analysis.judge.AiCallInfo;
import ai.tradepilot.analysis.judge.AiSpendHistory;
import ai.tradepilot.analysis.tradereview.TradeCause;
import ai.tradepilot.analysis.tradereview.TradeReviewNotes;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;

/** The trade review's request and how its answer is read (ADR-0135). */
class ClaudeTradeReviewWriterTest {

  private static final Clock CLOCK =
      Clock.fixed(Instant.parse("2026-12-25T10:00:00Z"), ZoneOffset.UTC);
  private static final AiCallInfo CALL = new AiCallInfo("claude-opus-5-5", 3000, 150, 3500);

  private static ClaudeTradeReviewWriter writer(String key, String cap) {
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
    return new ClaudeTradeReviewWriter(
        s, new DailyAiBudget(s, since -> AiSpendHistory.AiUsage.NONE, CLOCK), CLOCK);
  }

  @Test
  void sendsTheFactsWithTheRuleNotToOverlearn() {
    var params = writer("test-key", "5").params("The trade:\n- gold\n").rawParams();

    assertThat(params.system().orElseThrow().asString()).contains("One trade proves little.");
    assertThat(params.messages().getFirst().content().orElseThrow().asString())
        .isEqualTo("The trade:\n- gold");
  }

  @Test
  void withoutAKeyOrMoneyItSaysWhy() {
    assertThat(writer("", "5").write("facts").unavailable()).contains("No Claude API key");
    assertThat(writer("test-key", "0.01").write("facts").unavailable()).contains("Daily AI budget");
  }

  @Test
  void anAnswerWithAMissingPartCountsAsNone() {
    TradeReviewNotes full =
        ClaudeTradeReviewWriter.toNotes(
            new ClaudeTradeReview("a", "b\n c", TradeCause.NORMAL_LOSS, "d"), CALL);
    assertThat(full.written()).isTrue();
    assertThat(full.wentWrong()).isEqualTo("b c");

    assertThat(
            ClaudeTradeReviewWriter.toNotes(new ClaudeTradeReview("a", "b", null, "d"), CALL)
                .written())
        .isFalse();
    assertThat(
            ClaudeTradeReviewWriter.toNotes(
                    new ClaudeTradeReview("a", "b", TradeCause.LUCKY_WIN, " "), CALL)
                .written())
        .isFalse();
    assertThat(ClaudeTradeReviewWriter.toNotes(null, CALL).call()).isEqualTo(CALL);
  }
}
