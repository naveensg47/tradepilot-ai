package ai.tradepilot.signal.scorecard;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import ai.tradepilot.analysis.judge.SetupType;
import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.common.domain.TimeRange;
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

/** Adds up hand-made calls: wins, losses, a missed entry, one still live; cut and precision. */
class ScorecardServiceTest {

  private static final Instant NOW = Instant.parse("2026-12-11T12:00:00Z");

  private final DecisionRepository decisions = mock(DecisionRepository.class);
  private final ScorecardService service =
      new ScorecardService(decisions, Clock.fixed(NOW, ZoneOffset.UTC));

  @Test
  void addsUpOnlyTheCallsOfARange() {
    TimeRange day = new TimeRange(NOW.minus(Duration.ofDays(1)), NOW);
    when(decisions.findRecent(null, DecisionOutcome.SIGNAL, day, ScorecardService.MAX_CALLS + 1))
        .thenReturn(List.of(call(1, "BTCUSD", 1, closed(SignalStatus.TARGET_HIT, 3, "3"))));

    Scorecard card = service.between(day);

    assertThat(card.since()).isEqualTo(day.from());
    assertThat(card.lines().getFirst().wins()).isEqualTo(1);
    assertThatThrownBy(() -> service.between(TimeRange.ANY))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void anIdeaReadTwiceAtTheSameMomentIsCountedOnce() {
    Instant at = NOW.minus(Duration.ofHours(1));
    TimeRange day = new TimeRange(NOW.minus(Duration.ofDays(1)), NOW);
    when(decisions.findRecent(null, DecisionOutcome.SIGNAL, day, ScorecardService.MAX_CALLS + 1))
        .thenReturn(
            List.of(
                // Next candle: a new read, even at the same price.
                call(6, "XAUTUSD", at.plusSeconds(300), "3700", won()),
                // The repeat won and the first lost: the first stays, never the better one.
                call(5, "XAUTUSD", at.plusSeconds(1), "3700.0", won()),
                call(4, "XAUTUSD", at, "3700", lost()),
                call(3, "XAUTUSD", at, "3701", won()),
                call(2, "BTCUSD", at, "3700", won())));

    Scorecard every = service.between(day);
    Scorecard once = every.countingRepeatsOnce();

    assertThat(every.predictions()).hasSize(5);
    assertThat(every.repeats()).isZero();
    assertThat(once.repeats()).isEqualTo(1);
    assertThat(once.predictions())
        .extracting(Prediction::decisionId)
        .containsExactly(6L, 4L, 3L, 2L);
    assertThat(once.lines())
        .extracting(ScoreLine::symbol)
        .containsExactly("ALL", "BTCUSD", "XAUTUSD");
    assertThat(once.lines()).extracting(ScoreLine::calls).containsExactly(4, 1, 3);
    assertThat(once.lines().getFirst().wins()).isEqualTo(3);
    assertThat(once.lines().getFirst().losses()).isEqualTo(1);
  }

  private static SignalTracking won() {
    return closed(SignalStatus.TARGET_HIT, 3, "3");
  }

  private static SignalTracking lost() {
    return closed(SignalStatus.STOPPED, 0, "-1");
  }

  @Test
  void countsWinsLossesTargetsAndPoints() {
    // The period is filtered in SQL (R09; JdbcDecisionRepositoryIT covers that): the store returns
    // only calls of the last 7 days.
    when(decisions.findSince(
            DecisionOutcome.SIGNAL, NOW.minus(Duration.ofDays(7)), ScorecardService.MAX_CALLS + 1))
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
                call(5, "BTCUSD", 5, live())));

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
  void aCompleteCardSaysSoAndStatesItsPaperRules() {
    when(decisions.findSince(DecisionOutcome.SIGNAL, NOW.minus(Duration.ofDays(1)), 5_001))
        .thenReturn(List.of(call(1, "XAUTUSD", 1, closed(SignalStatus.STOPPED, 0, "-1"))));

    Scorecard card = service.lastDays(1);

    assertThat(card.truncated()).isFalse();
    assertThat(card.assumptionsVersion()).isEqualTo("paper-v2");
    assertThat(card.assumptions()).anyMatch(a -> a.contains("No trading fees"));
  }

  @Test
  void aPeriodWithMoreCallsThanTheCapIsMarkedPartialNotSilentlyCut() {
    List<Decision> many = new java.util.ArrayList<>();
    for (int i = 0; i <= ScorecardService.MAX_CALLS; i++) {
      many.add(call(i + 1, "BTCUSD", 1, closed(SignalStatus.STOPPED, 0, "-1")));
    }
    when(decisions.findSince(
            DecisionOutcome.SIGNAL, NOW.minus(Duration.ofDays(7)), ScorecardService.MAX_CALLS + 1))
        .thenReturn(many);

    Scorecard card = service.lastDays(7);

    assertThat(card.truncated()).isTrue();
    assertThat(card.predictions()).hasSize(ScorecardService.MAX_CALLS);
    assertThat(card.lines().getFirst().calls()).isEqualTo(ScorecardService.MAX_CALLS);
  }

  @Test
  void pointsKeepTheRPrecision() {
    // -0.333333R of a 6-point risk is -2.00 points; at two R decimals it read -1.98.
    when(decisions.findSince(DecisionOutcome.SIGNAL, NOW.minus(Duration.ofDays(1)), 5_001))
        .thenReturn(List.of(call(1, "XAUTUSD", 1, closed(SignalStatus.TIMED_OUT, 0, "-0.333333"))));

    assertThat(service.lastDays(1).predictions().getFirst().points()).isEqualByComparingTo("-2.00");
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
    return call(id, symbol, NOW.minus(Duration.ofHours(hoursAgo)), "3700", tracking);
  }

  /** A short made at a moment, at an entry price. */
  private static Decision call(
      long id, String symbol, Instant at, String entry, SignalTracking tracking) {
    TradeLevels levels =
        new TradeLevels(
            new BigDecimal(entry),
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
