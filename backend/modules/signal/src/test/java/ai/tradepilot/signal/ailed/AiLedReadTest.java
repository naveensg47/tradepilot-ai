package ai.tradepilot.signal.ailed;

import static org.assertj.core.api.Assertions.assertThat;

import ai.tradepilot.analysis.judge.claude.AiBudgetStatus;
import ai.tradepilot.signal.style.StyleProfile;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** When the AI reads the market itself, and the limits it is told (ADR-0037). */
class AiLedReadTest {

  private static final Instant QUARTER = Instant.parse("2026-12-11T14:15:00Z");
  private static final StyleProfile SCALP =
      new StyleProfile(
          "5m",
          3,
          new BigDecimal("1.2"),
          new BigDecimal("0.2"),
          new BigDecimal("0.75"),
          new BigDecimal("2.5"),
          Map.of("XAUTUSD", BigDecimal.TEN));

  @Test
  void readsGoldOnTheQuarterHour() {
    AiLedRead read = new AiLedRead(AiLedSettings.defaults(), () -> spent("1"));

    assertThat(read.notNow("XAUTUSD", QUARTER)).isEmpty();
    assertThat(read.notNow("XAUTUSD", QUARTER.plusSeconds(300))).get().asString().contains("15");
    assertThat(read.notNow("BTCUSD", QUARTER)).get().asString().contains("off for BTCUSD");
  }

  @Test
  void leavesTheRestOfTheBudgetForCodeSetups() {
    AiLedRead read = new AiLedRead(AiLedSettings.defaults(), () -> spent("4"));

    assertThat(read.notNow("XAUTUSD", QUARTER)).get().asString().contains("budget");
  }

  @Test
  void offMeansNeverAsked() {
    AiLedRead read = new AiLedRead(AiLedSettings.off(), () -> spent("0"));

    assertThat(read.notNow("XAUTUSD", QUARTER)).isPresent();
  }

  @Test
  void briefGivesTheStopRangeFirstTargetAndCosts() {
    AiLedRead read = new AiLedRead(AiLedSettings.defaults(), () -> spent("0"));

    String brief = read.brief("XAUTUSD", 8, SCALP);

    assertThat(brief)
        .contains("stop between 6 and 20 points")
        .contains("TP1 at least 5 points")
        .contains("at least 1.2x the risk")
        .contains("about 3 points per round trip");
  }

  /** A $5 budget with some spent. */
  private static AiBudgetStatus spent(String dollars) {
    return new AiBudgetStatus(
        BigDecimal.valueOf(5), new BigDecimal(dollars), 10, new BigDecimal("0.04"));
  }
}
