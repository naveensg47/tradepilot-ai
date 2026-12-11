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
  private static final Instant QUIET = Instant.parse("2026-12-11T20:15:00Z");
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
  void readsEveryFiveMinutesInTheNewYorkOpen() {
    AiLedRead read = new AiLedRead(AiLedSettings.defaults(), () -> spent("1"));

    // 14:15 and 14:20 UTC on a Thursday in December are 09:15 and 09:20 in New York.
    assertThat(read.inFastWindow(QUARTER)).isTrue();
    assertThat(read.notNow("XAUTUSD", QUARTER)).isEmpty();
    assertThat(read.notNow("XAUTUSD", QUARTER.plusSeconds(300))).isEmpty();
    assertThat(read.notNow("BTCUSD", QUARTER)).get().asString().contains("off for BTCUSD");
  }

  @Test
  void readsEveryThirtyMinutesInQuietHoursUnlessACandleIsBig() {
    AiLedRead read = new AiLedRead(AiLedSettings.defaults(), () -> spent("1"));

    assertThat(read.inFastWindow(QUIET)).isFalse();
    assertThat(read.notNow("XAUTUSD", QUIET)).get().asString().contains("every 30 minutes");
    assertThat(read.notNow("XAUTUSD", QUIET.plusSeconds(900))).isEmpty();
    assertThat(read.notNow("XAUTUSD", QUIET, 13, 8))
        .as("a 13-point candle on an 8-point day")
        .isEmpty();
  }

  @Test
  void leavesTheRestOfTheBudgetForCodeSetups() {
    AiLedRead read = new AiLedRead(AiLedSettings.defaults(), () -> spent("4.6"));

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
        .contains("TP1 at least 6 points")
        .contains("at least 1.2x the risk")
        .contains("about 3 points per round trip");
  }

  /** A $5 budget with some spent. */
  private static AiBudgetStatus spent(String dollars) {
    return new AiBudgetStatus(
        BigDecimal.valueOf(5), new BigDecimal(dollars), 10, new BigDecimal("0.04"));
  }
}
