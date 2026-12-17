package ai.tradepilot.signal.baseline;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import ai.tradepilot.analysis.judge.AiCallInfo;
import ai.tradepilot.analysis.judge.ReadyTrade;
import ai.tradepilot.analysis.judge.SetupJudgement;
import ai.tradepilot.analysis.judge.SetupType;
import ai.tradepilot.analysis.priceaction.PriceActionSetup;
import ai.tradepilot.analysis.priceaction.PriceActionSetupKind;
import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.marketdata.CandleRepository;
import ai.tradepilot.risk.sizing.PositionSize;
import ai.tradepilot.signal.decision.Decision;
import ai.tradepilot.signal.decision.DecisionOutcome;
import ai.tradepilot.signal.decision.DecisionRepository;
import ai.tradepilot.signal.decision.SignalStatus;
import ai.tradepilot.signal.decision.SignalTracking;
import ai.tradepilot.signal.decision.SkipReason;
import ai.tradepilot.signal.decision.TradeSignal;
import ai.tradepilot.signal.levels.TradeLevels;
import ai.tradepilot.signal.priceaction.PriceActionSnapshot;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Tests {@link BaselineComparisonService}: stances, agreement, both scores, latency (R16). */
class BaselineComparisonServiceTest {

  private static final Instant NOW = Instant.parse("2026-12-17T12:00:00Z");

  private final DecisionRepository decisions = mock(DecisionRepository.class);
  private final CandleRepository candles = mock(CandleRepository.class);
  private final BaselineComparisonService service =
      new BaselineComparisonService(decisions, candles, Clock.fixed(NOW, ZoneOffset.UTC));

  /** Open time of the decided candle: 09:00, so it closes at 09:05. */
  private static final Instant OPEN = Instant.parse("2026-12-17T09:00:00Z");

  private static SetupJudgement enter(Direction d) {
    return new SetupJudgement(
        true, d, SetupType.BREAKOUT, 4, "x", "why", List.of(), null, null, List.of());
  }

  private static SetupJudgement waitFor() {
    ReadyTrade rt =
        new ReadyTrade(Direction.LONG, SetupType.TREND_PULLBACK, 3, 100, 95, 110, 0, 0, 30, "dip");
    return new SetupJudgement(
        false, null, SetupType.NONE, 2, "x", "why", List.of(), null, null, List.of(rt));
  }

  private static SetupJudgement reject() {
    return new SetupJudgement(
        false, null, SetupType.NONE, 1, "x", "why", List.of(), null, null, List.of());
  }

  private static PriceActionSnapshot code(Direction d, double stop, double target) {
    return new PriceActionSnapshot(
        null,
        null,
        0,
        0,
        null,
        List.of(),
        List.of(),
        1,
        new PriceActionSetup(d, PriceActionSetupKind.MOMENTUM_BREAK, stop, target, false, "r"),
        "1h",
        null);
  }

  private static TradeSignal signal(Direction d, SignalStatus status, String resultR) {
    TradeLevels levels =
        new TradeLevels(
            new BigDecimal("100"),
            new BigDecimal("95"),
            new BigDecimal("105"),
            new BigDecimal("110"),
            new BigDecimal("115"),
            new BigDecimal("5"),
            new BigDecimal("2"),
            null);
    SignalTracking t =
        new SignalTracking(
            status,
            0,
            OPEN,
            OPEN,
            null,
            resultR == null ? null : new BigDecimal(resultR),
            null,
            null);
    return new TradeSignal(
        d,
        SetupType.BREAKOUT,
        4,
        levels,
        new PositionSize(1, BigDecimal.ONE, BigDecimal.ONE, BigDecimal.ONE, false),
        BigDecimal.TEN,
        t,
        null);
  }

  /** A decision at the 09:05 close of {@code symbol}. */
  private static Decision decision(
      long id,
      SetupJudgement j,
      TradeSignal signal,
      SkipReason skip,
      PriceActionSnapshot pa,
      long latency) {
    return new Decision(
        id,
        "XAUTUSD",
        Timeframe.M5,
        OPEN,
        OPEN.plusSeconds(310),
        new BigDecimal("100"),
        null,
        null,
        null,
        null,
        signal == null ? DecisionOutcome.SKIPPED : DecisionOutcome.SIGNAL,
        signal == null ? skip : null,
        null,
        j,
        latency > 0 ? new AiCallInfo("m", 1, 1, latency) : null,
        j == null ? null : "setup-judge-v10",
        signal,
        null,
        pa);
  }

  /** 24 5m candles after 09:05 that first rise to 111 (a long's target, a short's stop). */
  private static List<Candle> rising() {
    List<Candle> out = new ArrayList<>();
    for (int i = 0; i < 30; i++) {
      double high = i == 1 ? 111 : 103;
      out.add(
          new Candle(
              "XAUTUSD",
              Timeframe.M5,
              OPEN.plusSeconds(300L * (i + 1)),
              BigDecimal.valueOf(101),
              BigDecimal.valueOf(high),
              BigDecimal.valueOf(99),
              BigDecimal.valueOf(102),
              BigDecimal.ONE));
    }
    return out;
  }

  @Test
  void comparesStancesAgreementAndBothScores() {
    List<Decision> signals =
        List.of(
            // AI and code both long; AI won 1.5R on paper, the code's long reaches 110 (2R).
            decision(
                1,
                enter(Direction.LONG),
                signal(Direction.LONG, SignalStatus.TARGET_HIT, "1.5"),
                null,
                code(Direction.LONG, 95, 110),
                2000),
            // AI short, code long: opposite.
            decision(
                2,
                enter(Direction.SHORT),
                signal(Direction.SHORT, SignalStatus.STOPPED, "-1"),
                null,
                code(Direction.LONG, 95, 110),
                4000));
    List<Decision> skipped =
        List.of(
            // Code short (stop 105 hit when price rises to 111), AI waited.
            decision(3, waitFor(), null, SkipReason.NO_SETUP, code(Direction.SHORT, 105, 90), 1000),
            // Nobody.
            decision(4, reject(), null, SkipReason.NO_SETUP, null, 3000),
            // AI asked but no answer: counted apart, never a stance.
            decision(5, null, null, SkipReason.AI_UNAVAILABLE, null, 0),
            // Not asked at all (market closed): ignored.
            decision(6, null, null, SkipReason.MARKET_CLOSED, code(Direction.LONG, 95, 110), 0));
    when(decisions.findSince(eq(DecisionOutcome.SIGNAL), any(), anyInt())).thenReturn(signals);
    when(decisions.findSince(eq(DecisionOutcome.SKIPPED), any(), anyInt())).thenReturn(skipped);
    when(candles.findRange(eq("XAUTUSD"), eq(Timeframe.M5), any(), any())).thenReturn(rising());

    BaselineComparison r = service.lastDays(1);

    assertThat(r.closesAsked()).isEqualTo(4);
    assertThat(r.stances())
        .containsEntry(AiStance.ENTER, 2)
        .containsEntry(AiStance.WAIT, 1)
        .containsEntry(AiStance.REJECT, 1);
    assertThat(r.aiUnavailable()).isEqualTo(1);
    assertThat(r.agreement()).isEqualTo(new BaselineComparison.Agreement(1, 1, 0, 1, 0, 1));
    assertThat(r.ai().scored()).isEqualTo(2);
    assertThat(r.ai().totalR()).isEqualTo(0.5);
    // Code: two longs at +2R, one short at -1R.
    assertThat(r.code().setups()).isEqualTo(3);
    assertThat(r.code().wins()).isEqualTo(2);
    assertThat(r.code().losses()).isEqualTo(1);
    assertThat(r.code().totalR()).isEqualTo(3.0);
    assertThat(r.latency()).isEqualTo(new BaselineComparison.Latency(4, 2000, 4000, 4000));
    assertThat(r.promptVersions()).containsEntry("setup-judge-v10", 4);
    assertThat(r.truncated()).isFalse();
  }

  @Test
  void openCallsAndUnfinishedBaselinesAreNotScored() {
    when(decisions.findSince(eq(DecisionOutcome.SIGNAL), any(), anyInt()))
        .thenReturn(
            List.of(
                decision(
                    1,
                    enter(Direction.LONG),
                    signal(Direction.LONG, SignalStatus.ACTIVE, null),
                    null,
                    code(Direction.LONG, 95, 200),
                    1000)));
    when(decisions.findSince(eq(DecisionOutcome.SKIPPED), any(), anyInt())).thenReturn(List.of());
    // Only three candles after the close: the baseline is still open, not scored.
    when(candles.findRange(any(), any(), any(), any())).thenReturn(rising().subList(0, 3));

    BaselineComparison r = service.lastDays(1);

    assertThat(r.ai().setups()).isEqualTo(1);
    assertThat(r.ai().unscored()).isEqualTo(1);
    assertThat(r.code().unscored()).isEqualTo(1);
  }

  @Test
  void refusesPeriodsOutOfRange() {
    assertThatThrownBy(() -> service.lastDays(0)).isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> service.lastDays(31)).isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void latencyPercentiles() {
    BaselineComparison.Latency l =
        BaselineComparisonService.latency(
            List.of(100L, 200L, 300L, 400L, 500L, 600L, 700L, 800L, 900L, 1000L));
    assertThat(l).isEqualTo(new BaselineComparison.Latency(10, 500, 900, 1000));
    assertThat(BaselineComparisonService.latency(List.of()).calls()).isZero();
    assertThat(Duration.ofMillis(l.p90Millis())).isLessThan(Duration.ofSeconds(1));
  }
}
