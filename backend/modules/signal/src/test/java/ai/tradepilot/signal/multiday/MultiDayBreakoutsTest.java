package ai.tradepilot.signal.multiday;

import static ai.tradepilot.signal.multiday.HourCandles.SETTINGS;
import static ai.tradepilot.signal.multiday.HourCandles.SYMBOL;
import static ai.tradepilot.signal.multiday.HourCandles.candle;
import static ai.tradepilot.signal.multiday.HourCandles.quiet;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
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

/** Unit tests of {@link MultiDayBreakouts}: a breakout to 105.5 after quiet hours. */
class MultiDayBreakoutsTest {

  private final MultiDayRepository repository = mock(MultiDayRepository.class);
  private final CandleRepository candles = mock(CandleRepository.class);
  private final InstrumentCatalog instruments = mock(InstrumentCatalog.class);
  private final ExchangeGateway exchange = mock(ExchangeGateway.class);
  private final MarketHours hours = mock(MarketHours.class);
  private final DecisionRepository decisions = mock(DecisionRepository.class);
  private final List<Object> published = new ArrayList<>();
  private final List<Candle> stored = quiet();
  private MultiDayBreakouts breakouts;

  @BeforeEach
  void setUp() {
    stored.add(candle(stored.size(), 100, 106, 99, 105.5));
    when(candles.findLatest(any(), any(), any(), anyInt())).thenAnswer(c -> List.copyOf(stored));
    when(repository.findEnabled()).thenReturn(Optional.empty());
    when(repository.lastClosed(SYMBOL)).thenReturn(Optional.empty());
    when(repository.lastSignal(SYMBOL)).thenReturn(Optional.empty());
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
    breakouts = breakouts(SETTINGS);
  }

  /** The service with these settings, right after the newest candle closed. */
  private MultiDayBreakouts breakouts(MultiDaySettings settings) {
    return new MultiDayBreakouts(
        repository,
        settings,
        candles,
        instruments,
        exchange,
        hours,
        new PositionSizer(),
        SignalSettings.defaults(),
        decisions,
        published::add,
        Clock.fixed(stored.getLast().closeTime().plusSeconds(4), ZoneOffset.UTC));
  }

  @Test
  void aBreakoutBecomesASignalWithoutTheAi() {
    close(false);

    Decision d = signal().orElseThrow();
    assertThat(d.signal().setupType()).isEqualTo(SetupType.MULTI_DAY_BREAKOUT);
    assertThat(d.signal().direction()).isEqualTo(Direction.LONG);
    assertThat(d.signal().horizon().style()).isEqualTo(TradingStyle.SWING);
    assertThat(d.signal().levels().entry()).isEqualByComparingTo("105.5");
    assertThat(d.signal().levels().stop()).isEqualByComparingTo("95.5");
    assertThat(d.aiCall()).isNull();
    assertThat(d.judgement().summary()).contains("5-day high", "50-day trend");
    // The gate measures freshness from this time; it must be now and never a candle's own key.
    assertThat(Duration.between(d.candleOpenTime(), d.decidedAt())).isEqualTo(Duration.ofHours(1));
    assertThat(d.candleOpenTime()).isNotEqualTo(stored.getLast().openTime());
  }

  @Test
  void aCloseSeenLateStartsNothing() {
    close(true);
    assertThat(published).isEmpty();
  }

  @Test
  void insideTheRangeNothingHappens() {
    stored.set(stored.size() - 1, candle(stored.size() - 1, 100, 105, 95, 101));
    close(false);
    assertBlocked("Still waiting");
  }

  @Test
  void switchedOffStartsNothing() {
    when(repository.findEnabled()).thenReturn(Optional.of(false));
    close(false);
    assertBlocked("switched off");
  }

  @Test
  void neverRunsOnTheRealAccount() {
    when(exchange.isTestnet()).thenReturn(false);
    close(false);
    assertBlocked("only run on the testnet");
  }

  @Test
  void waitsDuringAPauseUnlessTheMarketIsListed() {
    when(hours.closedReason(any(), any())).thenReturn(Optional.of("Weekend pause"));
    close(false);
    assertBlocked("Weekend pause");

    breakouts = breakouts(startingInPauses(SYMBOL));
    assertThat(breakouts.markets().getFirst().startsInPauses()).isTrue();
    close(false);
    assertThat(signal()).isPresent();
  }

  @Test
  void listingOneMarketDoesNotOpenAnother() {
    when(hours.closedReason(any(), any())).thenReturn(Optional.of("Weekend pause"));
    breakouts = breakouts(startingInPauses("OTHER"));
    close(false);
    assertBlocked("Weekend pause");
  }

  @Test
  void everyOtherCheckStillHoldsDuringAPause() {
    when(hours.closedReason(any(), any())).thenReturn(Optional.of("Weekend pause"));
    breakouts = breakouts(startingInPauses(SYMBOL));
    when(exchange.isTestnet()).thenReturn(false);
    close(false);
    assertBlocked("only run on the testnet");

    when(exchange.isTestnet()).thenReturn(true);
    when(repository.marketTaken(SYMBOL)).thenReturn(true);
    close(false);
    assertBlocked("another trade is running");
  }

  @Test
  void waitsWhileAnotherTradeRunsOnTheMarket() {
    when(repository.marketTaken(SYMBOL)).thenReturn(true);
    close(false);
    assertBlocked("another trade is running");
  }

  @Test
  void startsNothingWhileTheMostAllowedAreOpen() {
    when(repository.open()).thenReturn(SETTINGS.maxOpen());
    close(false);
    assertBlocked("already open");
  }

  @Test
  void theCandleThatEndedATradeDoesNotStartTheNext() {
    when(repository.lastClosed(SYMBOL))
        .thenReturn(Optional.of(stored.getLast().openTime().plusSeconds(600)));
    close(false);
    assertBlocked("ended within this hour");

    when(repository.lastClosed(SYMBOL)).thenReturn(Optional.of(stored.getLast().openTime()));
    close(false);
    assertThat(signal()).isPresent();
  }

  @Test
  void joinsAMoveMissedWhileTheAppWasOffButOnlyOnce() {
    Instant missed = stored.getLast().closeTime();
    stored.add(candle(stored.size(), 105, 106, 103, 104));
    breakouts = breakouts(SETTINGS);
    close(false);

    Decision d = signal().orElseThrow();
    assertThat(d.signal().direction()).isEqualTo(Direction.LONG);
    assertThat(d.signal().levels().entry()).isEqualByComparingTo("104");
    assertThat(d.judgement().summary()).contains("joins the move late");
    assertThat(breakouts.markets().getFirst().note()).contains("joined late");

    published.clear();
    when(repository.lastSignal(SYMBOL)).thenReturn(Optional.of(missed.plusSeconds(4)));
    close(false);
    assertBlocked("Still waiting");
  }

  @Test
  void theChecksHoldForALateJoinToo() {
    stored.add(candle(stored.size(), 105, 106, 103, 104));
    breakouts = breakouts(SETTINGS);
    when(repository.marketTaken(SYMBOL)).thenReturn(true);
    close(false);
    assertBlocked("another trade is running");
  }

  @Test
  void saysWhichPricesAMarketWaitsFor() {
    MultiDayBreakouts.Market market = breakouts.markets().getFirst();
    assertThat(market.symbol()).isEqualTo(SYMBOL);
    assertThat(market.buyAbove()).isEqualByComparingTo("106");
    assertThat(market.sellBelow()).isEqualByComparingTo("95");
    assertThat(market.note()).isNull();
  }

  @Test
  void worksOutTheTradesOfBothStartPrices() {
    MultiDayBreakouts.StartPlans plans = breakouts.plans(SYMBOL).orElseThrow();
    assertThat(plans.buy().entry()).isEqualByComparingTo("106");
    assertThat(plans.sell().entry()).isEqualByComparingTo("95");
    BigDecimal risk = plans.buy().entry().subtract(plans.buy().stop());
    assertThat(risk).isPositive();
    assertThat(plans.buy().target3().subtract(plans.buy().entry()))
        .isEqualByComparingTo(risk.multiply(BigDecimal.TWO));
    assertThat(plans.sell().stop().subtract(plans.sell().entry())).isEqualByComparingTo(risk);
    assertThat(breakouts.plans("OTHER")).isEmpty();
  }

  /** The tested numbers, with one market that may also start during a pause. */
  private static MultiDaySettings startingInPauses(String symbol) {
    return new MultiDaySettings(true, List.of(SYMBOL), 0, 0, 0, 0, null, null, List.of(symbol), 24);
  }

  /** Announces the newest candle. */
  private void close(boolean late) {
    Candle newest = stored.getLast();
    breakouts.onCandleClosed(new CandleClosedEvent(newest, newest.closeTime(), late));
  }

  /** Nothing was sent, and the card says why. */
  private void assertBlocked(String why) {
    assertThat(published).isEmpty();
    assertThat(breakouts.markets().getFirst().note()).contains(why);
  }

  /** The published signal's decision. */
  private Optional<Decision> signal() {
    return published.stream()
        .filter(SignalCreatedEvent.class::isInstance)
        .map(e -> ((SignalCreatedEvent) e).decision())
        .findFirst();
  }
}
