package ai.tradepilot.signal.newsmove;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import ai.tradepilot.analysis.judge.SetupType;
import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.common.domain.Instrument;
import ai.tradepilot.common.domain.TakerTrade;
import ai.tradepilot.common.exchange.ExchangeGateway;
import ai.tradepilot.common.exchange.RecentTradesSource;
import ai.tradepilot.context.calendar.EconomicEvent;
import ai.tradepilot.context.calendar.EventCalendar;
import ai.tradepilot.context.calendar.EventImpact;
import ai.tradepilot.context.impact.NewsKind;
import ai.tradepilot.marketdata.InstrumentCatalog;
import ai.tradepilot.risk.sizing.PositionSizer;
import ai.tradepilot.signal.SignalSettings;
import ai.tradepilot.signal.decision.Decision;
import ai.tradepilot.signal.decision.DecisionRepository;
import ai.tradepilot.signal.decision.SignalCreatedEvent;
import ai.tradepilot.signal.newsmove.NewsMoveRepository.Reading;
import ai.tradepilot.signal.newsmove.NewsMoveRepository.Results;
import ai.tradepilot.signal.newsmove.NewsMoveRepository.Switch;
import ai.tradepilot.signal.newsmove.NewsMoveTrader.Release;
import ai.tradepilot.signal.pipeline.MarketHours;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/** Unit tests of {@link NewsMoveTrader}: gold at 4,000 before US inflation numbers. */
class NewsMoveTraderTest {

  private static final String GOLD = "XAUTUSD";
  private static final Instant RELEASE = Instant.parse("2027-01-13T13:30:00Z");
  private static final Release CPI = new Release(RELEASE, NewsKind.CPI);

  private final NewsMoveRepository repository = mock(NewsMoveRepository.class);
  private final EventCalendar calendar = mock(EventCalendar.class);
  private final RecentTradesSource trades = mock(RecentTradesSource.class);
  private final InstrumentCatalog instruments = mock(InstrumentCatalog.class);
  private final ExchangeGateway exchange = mock(ExchangeGateway.class);
  private final MarketHours hours = mock(MarketHours.class);
  private final DecisionRepository decisions = mock(DecisionRepository.class);
  private final List<Object> published = new ArrayList<>();
  private Instant now = RELEASE.plusSeconds(5);
  private NewsMoveTrader trader;

  @BeforeEach
  void setUp() {
    when(repository.findSwitch()).thenReturn(Optional.of(new Switch(true, false, RELEASE)));
    results("0");
    when(exchange.isTestnet()).thenReturn(true);
    when(hours.closedReason(any(), any())).thenReturn(Optional.empty());
    when(instruments.get(GOLD))
        .thenReturn(
            new Instrument(
                1,
                GOLD,
                "perpetual_futures",
                new BigDecimal("0.01"),
                new BigDecimal("0.001"),
                true));
    when(decisions.save(any())).thenAnswer(c -> c.getArgument(0));
    trader =
        new NewsMoveTrader(
            repository,
            new NewsMoveSettings(false, null, null, 0),
            calendar,
            trades,
            instruments,
            exchange,
            hours,
            new PositionSizer(),
            SignalSettings.defaults(),
            decisions,
            published::add,
            new MovingClock());
  }

  @AfterEach
  void stopTimer() {
    trader.destroy();
  }

  @Test
  void aJumpBecomesATradeInItsDirectionWithoutTheAi() {
    release("4000", "3992");

    Decision d = signal().orElseThrow();
    assertThat(d.signal().setupType()).isEqualTo(SetupType.NEWS_FIRST_MOVE);
    assertThat(d.signal().direction()).isEqualTo(Direction.SHORT);
    assertThat(d.signal().levels().entry()).isEqualByComparingTo("3990.00");
    assertThat(d.aiCall()).isNull();
    assertThat(d.judgement().summary()).contains("US inflation (CPI) came out", "-0.2%");
    // The safety checks measure how old it is from here, and the order is cancelled a minute later.
    assertThat(d.candleOpenTime().plus(Duration.ofMinutes(1))).isEqualTo(now);
    assertThat(stored().traded()).isTrue();
    assertThat(stored().movePct()).isEqualByComparingTo("-0.2");
  }

  @Test
  void risksAtMostOnePercent() {
    release("4000", "4008");
    BigDecimal reference = SignalSettings.defaults().referenceEquity();
    assertThat(signal().orElseThrow().signal().size().riskAmount())
        .isLessThanOrEqualTo(reference.movePointLeft(2));
  }

  @Test
  void aSmallMoveIsLeftAlone() {
    release("4000", "4003");
    assertSkipped("too small");
    assertThat(stored().movePct()).isEqualByComparingTo("0.075");
  }

  @Test
  void anOldPriceIsNotTraded() {
    when(trades.recent(GOLD)).thenReturn(List.of(trade(-3, "4000"), trade(1, "4010")));
    trader.decide(CPI);
    assertSkipped("No fresh gold price");
  }

  @Test
  void aComputerThatWasAsleepStartsNothing() {
    now = RELEASE.plusSeconds(9);
    release("4000", "4010");
    assertSkipped("busy or asleep");
  }

  @Test
  void anUnreadablePriceIsStoredAsSuch() {
    when(trades.recent(GOLD)).thenThrow(new IllegalStateException("down"));
    trader.readBefore();
    trader.decide(CPI);
    assertSkipped("could not be read in time");
  }

  @Test
  void neverRunsOnTheRealAccount() {
    when(exchange.isTestnet()).thenReturn(false);
    release("4000", "4010");
    assertSkipped("only run on the testnet");
  }

  @Test
  void waitsWhileAnotherGoldTradeRuns() {
    when(repository.marketTaken(GOLD)).thenReturn(true);
    release("4000", "4010");
    assertSkipped("another gold trade is running");
  }

  @Test
  void respectsMarketPauses() {
    when(hours.closedReason(any(), any())).thenReturn(Optional.of("Holiday."));
    release("4000", "4010");
    assertSkipped("Holiday.");
  }

  @Test
  void switchedOffInTheLastMomentStartsNothing() {
    when(repository.findSwitch()).thenReturn(Optional.of(new Switch(false, false, RELEASE)));
    release("4000", "4010");
    assertSkipped("switched off");
  }

  @Test
  void parksItselfAfterLosingThreeTimesTheRiskOfATrade() {
    now = RELEASE.minusSeconds(60);
    when(calendar.between(any(), any())).thenReturn(List.of(cpiEvent()));
    results("-3.1");
    trader.prepare();
    verify(repository).save(new Switch(false, true, now));
  }

  @Test
  void isOffUntilTheTraderSwitchesItOn() {
    when(repository.findSwitch()).thenReturn(Optional.empty());
    assertThat(trader.state().enabled()).isFalse();
    trader.switchTo(true);
    verify(repository).save(new Switch(true, false, now));
  }

  @Test
  void whenOffNothingIsReadAtAll() {
    now = RELEASE.minusSeconds(1);
    when(calendar.between(any(), any())).thenReturn(List.of(cpiEvent()));
    when(repository.findSwitch()).thenReturn(Optional.empty());
    trader.prepare();
    verify(trades, never()).recent(any());
  }

  /** The release comes out: a trade just before it, then one 5 seconds after it. */
  private void release(String before, String after) {
    when(trades.recent(GOLD)).thenReturn(List.of(trade(-3, before)));
    trader.readBefore();
    when(trades.recent(GOLD)).thenReturn(List.of(trade(4, after), trade(3, before)));
    trader.decide(CPI);
  }

  /** The rule's results, whatever the start. */
  private void results(String r) {
    when(repository.resultsSince(any()))
        .thenReturn(new Results(4, 1, new BigDecimal("-2"), new BigDecimal(r)));
  }

  /** Nothing was sent, and the reading says why. */
  private void assertSkipped(String why) {
    assertThat(published).isEmpty();
    assertThat(stored().traded()).isFalse();
    assertThat(stored().note()).contains(why);
  }

  /** The stored reading. */
  private Reading stored() {
    ArgumentCaptor<Reading> reading = ArgumentCaptor.forClass(Reading.class);
    verify(repository).add(reading.capture());
    return reading.getValue();
  }

  /** The published signal's decision. */
  private Optional<Decision> signal() {
    return published.stream()
        .filter(SignalCreatedEvent.class::isInstance)
        .map(e -> ((SignalCreatedEvent) e).decision())
        .findFirst();
  }

  private static TakerTrade trade(int second, String price) {
    return new TakerTrade(
        GOLD,
        new BigDecimal(price),
        BigDecimal.ONE,
        TakerTrade.Side.SELL,
        RELEASE.plusSeconds(second));
  }

  private static EconomicEvent cpiEvent() {
    return new EconomicEvent(1L, "CPI m/m", RELEASE, EventImpact.HIGH, "FEED", null, RELEASE);
  }

  /** The time the test set. */
  private final class MovingClock extends Clock {
    @Override
    public ZoneId getZone() {
      return ZoneOffset.UTC;
    }

    @Override
    public Clock withZone(ZoneId zone) {
      return this;
    }

    @Override
    public Instant instant() {
      return now;
    }
  }
}
