package ai.tradepilot.signal.rangetrial;

import static ai.tradepilot.signal.rangetrial.QuarterCandles.INDICATORS;
import static ai.tradepilot.signal.rangetrial.QuarterCandles.SYMBOL;
import static ai.tradepilot.signal.rangetrial.QuarterCandles.endingAt;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import ai.tradepilot.analysis.judge.SetupType;
import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.common.domain.Instrument;
import ai.tradepilot.common.domain.TradingStyle;
import ai.tradepilot.common.exchange.ExchangeGateway;
import ai.tradepilot.marketdata.CandleClosedEvent;
import ai.tradepilot.marketdata.CandleRepository;
import ai.tradepilot.marketdata.InstrumentCatalog;
import ai.tradepilot.risk.sizing.PositionSizer;
import ai.tradepilot.signal.SignalSettings;
import ai.tradepilot.signal.decision.Decision;
import ai.tradepilot.signal.decision.DecisionRepository;
import ai.tradepilot.signal.decision.SignalCreatedEvent;
import ai.tradepilot.signal.pipeline.MarketHours;
import ai.tradepilot.signal.rangetrial.RangeTrialRepository.Results;
import ai.tradepilot.signal.rangetrial.RangeTrialRepository.Switch;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Unit tests of {@link RangeTrial}: a stretch down to 935 in a range from 900 to 1100. */
class RangeTrialTest {

  private static final RangeTrialSettings SETTINGS =
      new RangeTrialSettings(true, List.of(SYMBOL), 0, null, 0);

  private final RangeTrialRepository repository = mock(RangeTrialRepository.class);
  private final CandleRepository candles = mock(CandleRepository.class);
  private final InstrumentCatalog instruments = mock(InstrumentCatalog.class);
  private final ExchangeGateway exchange = mock(ExchangeGateway.class);
  private final MarketHours hours = mock(MarketHours.class);
  private final DecisionRepository decisions = mock(DecisionRepository.class);
  private final List<Object> published = new ArrayList<>();
  private List<Candle> stored = endingAt(950, 935);
  private Instant now;
  private RangeTrial trial;

  @BeforeEach
  void setUp() {
    now = stored.getLast().closeTime().plusSeconds(4);
    when(candles.findLatest(any(), any(), any(), anyInt())).thenAnswer(c -> stored);
    when(repository.findSwitch()).thenReturn(Optional.empty());
    when(repository.lastClosed(SYMBOL)).thenReturn(Optional.empty());
    results("0");
    when(exchange.isTestnet()).thenReturn(true);
    when(hours.closedReason(any(), any())).thenReturn(Optional.empty());
    when(instruments.get(SYMBOL))
        .thenReturn(
            new Instrument(
                27,
                SYMBOL,
                "perpetual_futures",
                new BigDecimal("0.5"),
                new BigDecimal("0.001"),
                true));
    when(decisions.save(any())).thenAnswer(c -> c.getArgument(0));
    trial =
        new RangeTrial(
            repository,
            SETTINGS,
            candles,
            INDICATORS,
            instruments,
            exchange,
            hours,
            new PositionSizer(),
            SignalSettings.defaults(),
            decisions,
            published::add,
            Clock.fixed(now, ZoneOffset.UTC));
  }

  @Test
  void aStretchBecomesASignalWithoutTheAi() {
    close(false);

    Decision d = signal().orElseThrow();
    assertThat(d.signal().setupType()).isEqualTo(SetupType.RANGE_TRIAL);
    assertThat(d.signal().direction()).isEqualTo(Direction.LONG);
    assertThat(d.signal().horizon().style()).isEqualTo(TradingStyle.INTRADAY);
    assertThat(d.signal().levels().entry()).isEqualByComparingTo("935");
    assertThat(d.signal().levels().stop()).isEqualByComparingTo("850");
    assertThat(d.signal().levels().target3()).isEqualByComparingTo("1060");
    assertThat(d.aiCall()).isNull();
    assertThat(d.judgement().summary()).contains("bottom of its 4-day range");
    // The gate measures freshness from this time; it must be now and never a candle's own key.
    assertThat(Duration.between(d.candleOpenTime(), d.decidedAt()))
        .isEqualTo(Duration.ofMinutes(15));
  }

  @Test
  void aCloseSeenLateStartsNothing() {
    close(true);
    assertThat(published).isEmpty();
  }

  @Test
  void saysWhenThereIsNothingToTrade() {
    stored = endingAt(950, 950);
    close(false);
    assertBlocked("has not stretched far enough");

    stored = stored.subList(1, stored.size());
    close(false);
    assertBlocked("Not enough price history");
  }

  @Test
  void parkedStartsNothing() {
    when(repository.findSwitch()).thenReturn(Optional.of(new Switch(false, false, now)));
    close(false);
    assertThat(published).isEmpty();
    assertThat(trial.state().enabled()).isFalse();
  }

  @Test
  void parksItselfAfterLosingThreeTimesTheRiskOfATrade() {
    results("-3.0");
    close(false);
    assertThat(published).isEmpty();
    verify(repository).save(new Switch(false, true, now));
  }

  @Test
  void aSmallerLossDoesNotParkIt() {
    results("-2.99");
    close(false);
    assertThat(signal()).isPresent();
    verify(repository, never()).save(any());
  }

  @Test
  void onlyLossesSinceItWasSwitchedOnCountTowardParking() {
    Instant on = now.minusSeconds(3600);
    results("-9");
    when(repository.findSwitch()).thenReturn(Optional.of(new Switch(true, false, on)));
    when(repository.resultsSince(on))
        .thenReturn(new Results(0, 0, BigDecimal.ZERO, BigDecimal.ZERO));
    close(false);
    assertThat(signal()).isPresent();
  }

  @Test
  void switchingItOnAgainClearsTheParkedMark() {
    trial.switchTo(true);
    verify(repository).save(new Switch(true, false, now));
  }

  @Test
  void neverRunsOnTheRealAccount() {
    when(exchange.isTestnet()).thenReturn(false);
    close(false);
    assertBlocked("only runs on the testnet");
  }

  @Test
  void waitsWhileAnotherTradeRunsOnTheMarket() {
    when(repository.marketTaken(SYMBOL)).thenReturn(true);
    close(false);
    assertBlocked("another trade is running");
  }

  @Test
  void runsOneTradeAtATime() {
    when(repository.open()).thenReturn(1);
    close(false);
    assertBlocked("already has a trade open");
  }

  @Test
  void respectsMarketPauses() {
    when(hours.closedReason(any(), any())).thenReturn(Optional.of("Weekend pause"));
    close(false);
    assertBlocked("Weekend pause");
  }

  @Test
  void theCandleThatEndedATradeDoesNotStartTheNext() {
    when(repository.lastClosed(SYMBOL))
        .thenReturn(Optional.of(stored.getLast().openTime().plusSeconds(60)));
    close(false);
    assertBlocked("ended only minutes ago");
  }

  /** The trial's results, whatever the start. */
  private void results(String r) {
    when(repository.resultsSince(any()))
        .thenReturn(new Results(4, 1, new BigDecimal("-2"), new BigDecimal(r)));
  }

  /** Announces the newest candle. */
  private void close(boolean late) {
    Candle newest = stored.getLast();
    trial.onCandleClosed(new CandleClosedEvent(newest, newest.closeTime(), late));
  }

  /** Nothing was sent, and the card says why. */
  private void assertBlocked(String why) {
    assertThat(published).isEmpty();
    assertThat(trial.state().markets().getFirst().note()).contains(why);
  }

  /** The published signal's decision. */
  private Optional<Decision> signal() {
    return published.stream()
        .filter(SignalCreatedEvent.class::isInstance)
        .map(e -> ((SignalCreatedEvent) e).decision())
        .findFirst();
  }
}
