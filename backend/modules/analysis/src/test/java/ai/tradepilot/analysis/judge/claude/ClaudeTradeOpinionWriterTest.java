package ai.tradepilot.analysis.judge.claude;

import static org.assertj.core.api.Assertions.assertThat;

import ai.tradepilot.analysis.judge.AiCallInfo;
import ai.tradepilot.analysis.judge.AiSpendHistory;
import ai.tradepilot.analysis.tradeopinion.TradeOpinionNotes;
import ai.tradepilot.analysis.tradeopinion.TradeVerdict;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;

/** The request for an opinion on a rule's trade and how its answer is read (ADR-0175). */
class ClaudeTradeOpinionWriterTest {

  private static final Clock CLOCK =
      Clock.fixed(Instant.parse("2026-12-29T10:00:00Z"), ZoneOffset.UTC);
  private static final AiCallInfo CALL = new AiCallInfo("claude-opus-5-5", 3000, 150, 3500);

  private static ClaudeTradeOpinionWriter writer(String key, String cap) {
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
    return new ClaudeTradeOpinionWriter(
        s, new DailyAiBudget(s, since -> AiSpendHistory.AiUsage.NONE, CLOCK), CLOCK);
  }

  @Test
  void tellsTheAiThatTheRuleDecides() {
    var params = writer("test-key", "5").params("The trade:\n- buy\n").rawParams();

    assertThat(params.system().orElseThrow().asString()).contains("the rule alone decides");
    assertThat(params.messages().getFirst().content().orElseThrow().asString())
        .isEqualTo("The trade:\n- buy");
  }

  @Test
  void withoutAKeyOrMoneyItSaysWhy() {
    assertThat(writer("", "5").write("facts").unavailable()).contains("No Claude API key");
    assertThat(writer("test-key", "0.01").write("facts").unavailable()).contains("Daily AI budget");
  }

  @Test
  void anAnswerWithAMissingPartCountsAsNone() {
    TradeOpinionNotes full =
        ClaudeTradeOpinionWriter.toNotes(
            new ClaudeTradeOpinion("a", "b\n c", TradeVerdict.UNSURE, "d"), CALL);
    assertThat(full.written()).isTrue();
    assertThat(full.against()).isEqualTo("b c");

    assertThat(
            ClaudeTradeOpinionWriter.toNotes(new ClaudeTradeOpinion("a", "b", null, "d"), CALL)
                .written())
        .isFalse();
    assertThat(ClaudeTradeOpinionWriter.toNotes(null, CALL).call()).isEqualTo(CALL);
  }
}
