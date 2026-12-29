package ai.tradepilot.backtest.research.adopt;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import ai.tradepilot.analysis.setup.Bars;
import ai.tradepilot.analysis.setup.TestBars;
import ai.tradepilot.backtest.research.adopt.StrategyTrial.Outcome;
import ai.tradepilot.backtest.research.adopt.StrategyTrial.Practice;
import ai.tradepilot.backtest.research.engine.CostModel;
import ai.tradepilot.backtest.research.engine.TradingRules;
import ai.tradepilot.backtest.research.search.ResearchInputs;
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.common.domain.TradingStyle;
import ai.tradepilot.common.strategy.AdoptedStrategy;
import ai.tradepilot.common.strategy.PlaybookRegime;
import ai.tradepilot.common.strategy.SetupFamily;
import ai.tradepilot.risk.discipline.DisciplineSettings;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/** Tests the trial of new strategies (ADR-0148) with a real replay on hand-made candles. */
class StrategyTrialServiceTest {

  private static final UUID USER = UUID.randomUUID();
  private static final int CANDLES = 1500;
  private static final Instant NOW = Instant.ofEpochSecond(TestBars.START + CANDLES * 900L + 60);
  private static final Duration DAYS_3 = Duration.ofDays(3);

  private final AdoptedStrategyRepository adopted = mock(AdoptedStrategyRepository.class);
  private final StrategyTrialRepository trials = mock(StrategyTrialRepository.class);
  private final ResearchInputs inputs = mock(ResearchInputs.class);
  private final StrategyTrialService service =
      new StrategyTrialService(
          adopted, trials, inputs, new TrialSettings(3, 2), Clock.fixed(NOW, ZoneOffset.UTC));

  @BeforeEach
  void aSwingingMarketWithoutCosts() {
    when(adopted.usersWithActive()).thenReturn(List.of(USER));
    when(inputs.limits(USER)).thenReturn(mock(DisciplineSettings.class));
    when(inputs.costs(anyString(), anyInt(), any())).thenReturn(new CostModel(0, 0, 0, 0));
    when(inputs.rules(anyString(), any()))
        .thenReturn(new TradingRules(100, 1000, 1000, 0, ZoneId.of("UTC"), false));
    double[][] rows = new double[CANDLES][];
    for (int i = 0; i < CANDLES; i++) {
      double p = 1000 + 40 * Math.sin(i * Math.PI / 20);
      rows[i] = TestBars.bar(p, p + 3, p - 3, p + 1);
    }
    Bars bars = TestBars.of(rows);
    when(inputs.labelled(anyString(), any(), anyInt(), any()))
        .thenReturn(new ResearchInputs.Labelled(bars, new byte[CANDLES]));
  }

  @Test
  void aStrategyWithoutATradeStartsWhenTheDaysAreOver() {
    onTrial(quiet(5, null), NOW.minus(DAYS_3));

    service.checkAll();

    assertThat(recorded(5)).isEqualTo(Practice.NONE);
    verify(trials).finish(List.of(5L), Outcome.PASSED, NOW);
  }

  @Test
  void aStrategyThatDidNotLoseTooMuchStarts() {
    onTrial(winning(5), NOW.minus(DAYS_3));

    service.checkAll();

    Practice practice = recorded(5);
    assertThat(practice.closed()).isPositive();
    assertThat(practice.wins()).isPositive();
    assertThat(practice.totalR()).isPositive();
    verify(trials).finish(List.of(5L), Outcome.PASSED, NOW);
  }

  @Test
  void aStrategyThatLostTwoTradesWorthKeepsPractising() {
    onTrial(losing(5), NOW.minus(DAYS_3));

    service.checkAll();

    assertThat(recorded(5).totalR()).isLessThanOrEqualTo(-2);
    verify(trials, never()).finish(any(), any(), any());
  }

  @Test
  void nothingStartsBeforeTheDaysAreOver() {
    onTrial(winning(5), NOW.minus(DAYS_3).plusSeconds(1));

    service.checkAll();

    verify(trials).record(eq(5L), any(), eq(NOW));
    verify(trials, never()).finish(any(), any(), any());
  }

  @Test
  void onlyTradesSinceTheAdoptionCount() {
    onTrial(losing(5), NOW.minus(DAYS_3));
    service.checkAll();
    int inThreeDays = recorded(5).closed();

    StrategyTrialRepository later = mock(StrategyTrialRepository.class);
    when(later.running(USER))
        .thenReturn(List.of(trial(5, NOW.minus(Duration.ofHours(1)), Practice.NONE)));
    new StrategyTrialService(
            adopted, later, inputs, new TrialSettings(3, 2), Clock.fixed(NOW, ZoneOffset.UTC))
        .checkAll();
    ArgumentCaptor<Practice> saved = ArgumentCaptor.forClass(Practice.class);
    verify(later).record(eq(5L), saved.capture(), any());

    // The market turns every five hours: about 14 crossings in three days, at most one in an hour.
    assertThat(inThreeDays).isBetween(10, 16);
    assertThat(saved.getValue().closed()).isLessThanOrEqualTo(1);
  }

  @Test
  void withoutPricesItStaysOnTrial() {
    onTrial(quiet(5, null), NOW.minus(DAYS_3));
    when(inputs.ensureHistory(anyString(), any(), anyInt(), any()))
        .thenThrow(new IllegalStateException("exchange down"));

    service.checkAll();

    verify(trials, never()).record(anyLong(), any(), any());
    verify(trials, never()).finish(any(), any(), any());
  }

  @Test
  void aPlaybookIsJudgedAndStartedAsOne() {
    AdoptedStrategy trending = quiet(5, PlaybookRegime.TRENDING);
    AdoptedStrategy sideways = quiet(6, PlaybookRegime.RANGING);
    when(adopted.active(USER)).thenReturn(List.of(trending, sideways, quiet(7, null, "ETHUSD")));
    Instant start = NOW.minus(Duration.ofDays(1)).minusSeconds(60);
    when(trials.running(USER))
        .thenReturn(
            List.of(
                trial(5, start, new Practice(0, 1, 0, -1.1)),
                trial(6, start, new Practice(1, 1, 1, 1.5))));
    when(trials.finish(any(), any(), any())).thenReturn(2);

    Map<Long, StrategyTrialService.Progress> progress = service.progress(USER);

    assertThat(progress).containsOnlyKeys(5L, 6L);
    StrategyTrialService.Progress both = progress.get(5L);
    assertThat(both).isEqualTo(progress.get(6L));
    assertThat(both.day()).isEqualTo(2);
    assertThat(both.days()).isEqualTo(3);
    assertThat(both.extended()).isFalse();
    assertThat(both.practice().closed()).isEqualTo(2);
    assertThat(both.practice().totalR()).isCloseTo(0.4, within(1e-9));
    assertThat(service.startNow(USER, 6)).isTrue();
    verify(trials).finish(List.of(5L, 6L), Outcome.STARTED_BY_TRADER, NOW);
    assertThat(service.startNow(USER, 7)).as("not on trial").isFalse();
  }

  @Test
  void aLongerTrialSaysSo() {
    when(adopted.active(USER)).thenReturn(List.of(quiet(5, null)));
    when(trials.running(USER))
        .thenReturn(List.of(trial(5, NOW.minus(Duration.ofDays(5)), new Practice(0, 2, 0, -2.1))));

    StrategyTrialService.Progress p = service.progress(USER).get(5L);

    assertThat(p.day()).isEqualTo(3);
    assertThat(p.extended()).isTrue();
  }

  @Test
  void nothingIsLoadedWithoutATrial() {
    when(adopted.active(USER)).thenReturn(List.of(quiet(5, null)));

    service.checkAll();

    verifyNoInteractions(inputs);
  }

  /** Puts one strategy on a three-day trial. */
  private void onTrial(AdoptedStrategy strategy, Instant start) {
    when(adopted.active(USER)).thenReturn(List.of(strategy));
    when(trials.running(USER)).thenReturn(List.of(trial(strategy.id(), start, Practice.NONE)));
  }

  private static StrategyTrial trial(long id, Instant start, Practice practice) {
    return new StrategyTrial(id, start, start.plus(DAYS_3), practice);
  }

  /** The practice result stored for an adoption. */
  private Practice recorded(long id) {
    ArgumentCaptor<Practice> saved = ArgumentCaptor.forClass(Practice.class);
    verify(trials).record(eq(id), saved.capture(), eq(NOW));
    return saved.getValue();
  }

  /** A one-point stop: nearly every trade is stopped out. */
  private static AdoptedStrategy losing(long id) {
    return strategy(id, "BTCUSD", Map.of("fast", 3, "slow", 8), "1", "100", null);
  }

  /** A wide stop and a near target: the swings reach it. */
  private static AdoptedStrategy winning(long id) {
    return strategy(id, "BTCUSD", Map.of("fast", 3, "slow", 8), "60", "10", null);
  }

  private static AdoptedStrategy quiet(long id, PlaybookRegime regime) {
    return quiet(id, regime, "BTCUSD");
  }

  /** Two averages that never cross: no trades. */
  private static AdoptedStrategy quiet(long id, PlaybookRegime regime, String symbol) {
    return strategy(id, symbol, Map.of("fast", 8, "slow", 8), "10", "20", regime);
  }

  private static AdoptedStrategy strategy(
      long id,
      String symbol,
      Map<String, Integer> params,
      String stop,
      String target,
      PlaybookRegime regime) {
    return new AdoptedStrategy(
        id,
        symbol,
        TradingStyle.INTRADAY,
        SetupFamily.EMA_CROSS,
        Timeframe.M15,
        params,
        new BigDecimal(stop),
        new BigDecimal(target),
        BigDecimal.ZERO,
        4,
        "c" + id,
        Instant.EPOCH,
        regime,
        false,
        regime == null ? null : "pb1");
  }
}
