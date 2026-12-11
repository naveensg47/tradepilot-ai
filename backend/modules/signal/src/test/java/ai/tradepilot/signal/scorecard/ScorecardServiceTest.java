package ai.tradepilot.signal.scorecard;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import ai.tradepilot.analysis.judge.SetupType;
import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.risk.sizing.PositionSize;
import ai.tradepilot.signal.decision.Decision;
import ai.tradepilot.signal.decision.DecisionOutcome;
import ai.tradepilot.signal.decision.DecisionRepository;
import ai.tradepilot.signal.decision.SignalStatus;
import ai.tradepilot.signal.decision.SignalTracking;
import ai.tradepilot.signal.decision.TradeSignal;
import ai.tradepilot.signal.levels.TradeLevels;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Adds up hand-made calls: wins, losses, a missed entry, one still live, one too old. */
class ScorecardServiceTest {

  private static final Instant NOW = Instant.parse("2026-12-11T12:00:00Z");

  private final DecisionRepository decisions = mock(DecisionRepository.class);
  private final ScorecardService service =
      new ScorecardService(decisions, Clock.fixed(NOW, ZoneOffset.UTC));

  @Test
  void countsWinsLossesTargetsAndPoints() {
    when(decisions.findRecent(null, DecisionOutcome.SIGNAL, ScorecardService.MAX_CALLS))
        .thenReturn(
            List.of(
                // Gold short, risk 6: TP1 then break-even, +0.8R = +4.8 points.
                call(1, "XAUTUSD", 1, closed(SignalStatus.STOPPED, 1, "0.8")),
                // Gold long, risk 6: stopped, -1R = -6 points.
                call(2, "XAUTUSD", 2, closed(SignalStatus.STOPPED, 0, "-1")),
                // Gold: entry never came.
                call(3, "XAUTUSD", 3, closed(SignalStatus.EXPIRED, 0, "0")),
                // Bitcoin: TP3, +3R of 6 = +18 points.
                call(4, "BTCUSD", 4, closed(SignalStatus.TARGET_HIT, 3, "3")),
                // Bitcoin: still in the trade.
                call(5, "BTCUSD", 5, live()),
                // Too old for a 7-day card.
                call(6, "BTCUSD", 24 * 8, closed(SignalStatus.STOPPED, 0, "-1"))));

    Scorecard card = service.lastDays(7);

    assertThat(card.predictions()).hasSize(5);
    ScoreLine all = card.lines().getFirst();
    assertThat(all.symbol()).isEqualTo(ScorecardService.ALL);
    assertThat(all.calls()).isEqualTo(5);
    assertThat(all.wins()).isEqualTo(2);
    assertThat(all.losses()).isEqualTo(1);
    assertThat(all.missed()).isEqualTo(1);
    assertThat(all.waitingOrLive()).isEqualTo(1);
    assertThat(all.winRatePct()).isEqualByComparingTo("66.7");
    assertThat(all.tp1Hits()).isEqualTo(2);
    assertThat(all.tp3Hits()).isEqualTo(1);
    assertThat(all.pointsWon()).isEqualByComparingTo("22.8");
    assertThat(all.pointsLost()).isEqualByComparingTo("-6");
    assertThat(all.netPoints()).isEqualByComparingTo("16.8");
    assertThat(card.lines())
        .extracting(ScoreLine::symbol)
        .containsExactly("ALL", "BTCUSD", "XAUTUSD");

    Prediction first = card.predictions().getFirst();
    assertThat(first.result()).isEqualTo(CallResult.WIN);
    assertThat(first.points()).isEqualByComparingTo("4.8");
    assertThat(first.targetPoints()).isEqualByComparingTo("10");
    assertThat(first.riskPoints()).isEqualByComparingTo("6");
  }

  @Test
  void rejectsAnOddPeriod() {
    assertThatThrownBy(() -> service.lastDays(0)).isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> service.lastDays(91)).isInstanceOf(IllegalArgumentException.class);
  }

  /** A finished call. */
  private static SignalTracking closed(SignalStatus status, int bestTarget, String r) {
    return new SignalTracking(
        status,
        bestTarget,
        status == SignalStatus.EXPIRED ? null : NOW.minusSeconds(600),
        NOW.minusSeconds(60),
        new BigDecimal("3700"),
        new BigDecimal(r),
        new BigDecimal("1.2"),
        new BigDecimal("-0.3"));
  }

  /** A call in the trade. */
  private static SignalTracking live() {
    return new SignalTracking(
        SignalStatus.ACTIVE, 0, NOW.minusSeconds(300), null, null, null, null, null);
  }

  /** A signal decision {@code hoursAgo} old with entry 3700, risk 6 and TP1 10 points away. */
  private static Decision call(long id, String symbol, long hoursAgo, SignalTracking tracking) {
    Instant at = NOW.minus(Duration.ofHours(hoursAgo));
    TradeLevels levels =
        new TradeLevels(
            new BigDecimal("3700"),
            new BigDecimal("3706"),
            new BigDecimal("3690"),
            new BigDecimal("3685"),
            new BigDecimal("3680"),
            new BigDecimal("6"),
            new BigDecimal("3.33"),
            null);
    TradeSignal signal =
        new TradeSignal(
            Direction.SHORT,
            SetupType.BREAKOUT,
            3,
            levels,
            new PositionSize(10, BigDecimal.TEN, BigDecimal.TEN, BigDecimal.ONE, false),
            new BigDecimal("10000"),
            tracking,
            null);
    return new Decision(
        id,
        symbol,
        Timeframe.M5,
        at.minusSeconds(300),
        at,
        new BigDecimal("3700"),
        null,
        null,
        null,
        null,
        DecisionOutcome.SIGNAL,
        null,
        null,
        null,
        null,
        null,
        signal);
  }
}
