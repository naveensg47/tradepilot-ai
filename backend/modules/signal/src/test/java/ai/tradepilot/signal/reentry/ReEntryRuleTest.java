package ai.tradepilot.signal.reentry;

import static org.assertj.core.api.Assertions.assertThat;

import ai.tradepilot.analysis.judge.ReadyTrade;
import ai.tradepilot.analysis.judge.SetupType;
import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.common.domain.Timeframe;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/**
 * The one re-entry after a wick stop-out (ADR-0060), on a gold buy stopped at 3650 with targets
 * 3665/3672/3680 and an average range of 10 points.
 */
class ReEntryRuleTest {

  private static final double ATR = 10;
  private static final ReEntrySettings SETTINGS =
      new ReEntrySettings(true, Duration.ofMinutes(30), 1.0, 0.1, 0.2, 15);
  private static final StopOut OUT =
      new StopOut(7, 70, "XAUTUSD", Direction.LONG, 3650, Instant.parse("2026-12-14T09:03:00Z"));
  private static final ReEntryRule.Original ORIGINAL =
      new ReEntryRule.Original(Direction.LONG, SetupType.TREND_PULLBACK, 4, 3665, 3672, 3680);

  @Test
  void wickThatClosesBackGivesOneReEntryBeyondTheWick() {
    Optional<ReadyTrade> idea =
        ReEntryRule.check(
            OUT,
            ORIGINAL,
            List.of(candle(3655, 3656, 3646, 3651), candle(3651, 3656, 3650, 3654)),
            ATR,
            SETTINGS);

    assertThat(idea).isPresent();
    assertThat(idea.get().trigger()).isEqualTo(3654.0);
    assertThat(idea.get().stop()).isEqualTo(3644.0);
    assertThat(idea.get().target1()).isEqualTo(3665.0);
    assertThat(idea.get().reason()).contains("wick to 3646").contains("closed back at 3654");
  }

  @Test
  void deepBreakIsNotReEntered() {
    assertThat(
            ReEntryRule.check(
                OUT, ORIGINAL, List.of(candle(3655, 3656, 3638, 3652)), ATR, SETTINGS))
        .isEmpty();
  }

  @Test
  void noReEntryWhileThePriceStaysBelowTheStop() {
    assertThat(
            ReEntryRule.check(
                OUT, ORIGINAL, List.of(candle(3655, 3656, 3646, 3649)), ATR, SETTINGS))
        .isEmpty();
  }

  @Test
  void noReEntryOnceTargetOneTraded() {
    assertThat(
            ReEntryRule.check(
                OUT, ORIGINAL, List.of(candle(3648, 3666, 3646, 3660)), ATR, SETTINGS))
        .isEmpty();
  }

  /** A gold 5-minute candle. */
  private static Candle candle(double open, double high, double low, double close) {
    return new Candle(
        "XAUTUSD",
        Timeframe.fromCode("5m"),
        Instant.parse("2026-12-14T09:00:00Z"),
        BigDecimal.valueOf(open),
        BigDecimal.valueOf(high),
        BigDecimal.valueOf(low),
        BigDecimal.valueOf(close),
        BigDecimal.ONE);
  }
}
