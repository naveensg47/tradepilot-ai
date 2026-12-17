package ai.tradepilot.analysis.judge.claude;

import static org.assertj.core.api.Assertions.assertThat;

import ai.tradepilot.analysis.gameplan.GamePlanNotes;
import ai.tradepilot.analysis.judge.AiCallInfo;
import ai.tradepilot.analysis.judge.AiSpendHistory;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The game plan request (schema derived, prompt sent) and how an answer is cleaned up. */
class ClaudeGamePlanWriterTest {

  private static final Clock CLOCK =
      Clock.fixed(Instant.parse("2026-12-17T07:00:00Z"), ZoneOffset.UTC);
  private static final AiCallInfo CALL = new AiCallInfo("claude-opus-5-5", 3000, 400, 2500);

  private static ClaudeSettings settings(String key) {
    return new ClaudeSettings(
        key,
        "claude-opus-5-5",
        "medium",
        8000,
        Duration.ofSeconds(30),
        300,
        new BigDecimal("5"),
        new BigDecimal("4"),
        new BigDecimal("20"),
        new BigDecimal("0.05"));
  }

  private static ClaudeGamePlanWriter writer(String key) {
    ClaudeSettings s = settings(key);
    return new ClaudeGamePlanWriter(
        s, new DailyAiBudget(s, since -> AiSpendHistory.AiUsage.NONE, CLOCK), CLOCK);
  }

  @Test
  void theRequestCarriesTheSchemaPromptAndFacts() {
    var params = writer("test-key").params("XAUTUSD facts").rawParams();

    assertThat(params.model().asString()).isEqualTo("claude-opus-5-5");
    assertThat(params.system().orElseThrow().asString()).contains("today's game plan");
    assertThat(params.messages()).hasSize(1);
  }

  @Test
  void withoutAKeyNoCallIsMade() {
    GamePlanNotes notes = writer("").write("facts");

    assertThat(notes.written()).isFalse();
    assertThat(notes.unavailable()).isEqualTo("No Claude API key configured");
  }

  @Test
  void anAnswerIsTrimmedAndIncompleteRowsDropped() {
    var plan =
        new ClaudeGamePlan(
            List.of(
                new ClaudeGamePlan.Market(
                    " XAUTUSD ",
                    ClaudeGamePlan.Lean.UP,
                    "Buyers held yesterday's low twice.",
                    List.of(
                        new ClaudeGamePlan.KeyLevel(2650.5, "yesterday's low"),
                        new ClaudeGamePlan.KeyLevel(0, "nonsense")),
                    "A buy on a close above 2,680.",
                    "A buy if 2,650 holds with a long lower wick."),
                new ClaudeGamePlan.Market(null, ClaudeGamePlan.Lean.WAIT, "x", null, null, null)),
            "US CPI at 13:30 UTC decides gold's day.");

    GamePlanNotes notes = ClaudeGamePlanWriter.toNotes(plan, CALL);

    assertThat(notes.written()).isTrue();
    assertThat(notes.markets())
        .singleElement()
        .satisfies(m -> {
          assertThat(m.symbol()).isEqualTo("XAUTUSD");
          assertThat(m.lean()).isEqualTo(GamePlanNotes.Lean.UP);
          assertThat(m.levels())
              .singleElement()
              .satisfies(l -> {
                assertThat(l.price()).isEqualByComparingTo("2650.5");
                assertThat(l.label()).isEqualTo("yesterday's low");
              });
        });
    assertThat(notes.watch()).startsWith("US CPI");
  }
}
