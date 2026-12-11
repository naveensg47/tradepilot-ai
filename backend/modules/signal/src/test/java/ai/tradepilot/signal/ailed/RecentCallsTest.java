package ai.tradepilot.signal.ailed;

import static org.assertj.core.api.Assertions.assertThat;

import ai.tradepilot.signal.scorecard.CallResult;
import ai.tradepilot.signal.scorecard.Prediction;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The AI's track record as it reads it (ADR-0037, daily learning). */
class RecentCallsTest {

  private static final Instant T = Instant.parse("2026-12-11T10:15:00Z");

  @Test
  void summarisesWinsLossesByDirectionAndSetup() {
    String text =
        RecentCalls.describe(
            "XAUTUSD",
            List.of(
                call("SHORT", "LIQUIDITY_SWEEP", CallResult.WIN, 2, "12"),
                call("LONG", "BREAK_RETEST", CallResult.LOSS, 0, "-8"),
                call("LONG", "BREAK_RETEST", CallResult.WIN, 1, "6"),
                call("LONG", "BREAKOUT", CallResult.WAITING, 0, null)));

    assertThat(text)
        .contains("3 finished calls, 2 won, 1 lost (66.7% win rate), net +10 points")
        .contains("TP1 reached 2 times, TP2 1, TP3 0")
        .contains("LONG 1 won 1 lost -2; SHORT 1 won 0 lost +12")
        .contains("BREAK_RETEST 1 won 1 lost -2; LIQUIDITY_SWEEP 1 won 0 lost +12")
        .contains("Dec 11 10:15 SHORT LIQUIDITY_SWEEP: win, +12 points")
        .doesNotContain("BREAKOUT");
  }

  @Test
  void noFinishedCallsMeansNoRecord() {
    assertThat(
            RecentCalls.describe(
                "XAUTUSD", List.of(call("LONG", "BREAKOUT", CallResult.WAITING, 0, null))))
        .isEmpty();
  }

  @Test
  void theRecordReachesTheBrief() {
    AiLedRead read =
        new AiLedRead(AiLedSettings.defaults(), () -> null, symbol -> "- 3 finished calls\n");

    assertThat(
            read.brief(
                "XAUTUSD",
                8,
                ai.tradepilot.signal.style.TradingStyleSettings.defaultSettings()
                    .profile(ai.tradepilot.common.domain.TradingStyle.SCALP)))
        .contains("Your own recent calls on this instrument")
        .contains("- 3 finished calls");
  }

  @Test
  void theLatestReviewsLessonsAreListed() {
    String text =
        RecentCalls.lessonLines(
            new ai.tradepilot.signal.review.DailyReview(
                1L,
                java.time.LocalDate.of(2026, 12, 11),
                "Asia/Kolkata",
                T,
                T,
                4,
                2,
                2,
                BigDecimal.ONE,
                "ok",
                List.of("Wait for a close below 3,700 before shorting."),
                true,
                "report",
                "facts",
                "claude-opus-5-5",
                10,
                10,
                T));

    assertThat(text)
        .contains("lessons you wrote in your review of 2026-12-11")
        .contains("  - Wait for a close below 3,700 before shorting.");
  }

  /** One call with its result. */
  private static Prediction call(
      String direction, String setup, CallResult result, int best, String points) {
    return new Prediction(
        1,
        "XAUTUSD",
        T,
        direction,
        setup,
        3,
        BigDecimal.valueOf(4000),
        BigDecimal.valueOf(3992),
        BigDecimal.valueOf(4006),
        BigDecimal.valueOf(4010),
        BigDecimal.valueOf(4014),
        BigDecimal.valueOf(6),
        BigDecimal.valueOf(8),
        result,
        best,
        points == null ? null : new BigDecimal(points),
        null,
        null);
  }
}
