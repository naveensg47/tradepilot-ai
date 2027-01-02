package ai.tradepilot.signal.hours;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import ai.tradepilot.analysis.judge.SetupType;
import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.common.domain.Instrument;
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.common.exchange.ExchangeGateway;
import ai.tradepilot.marketdata.CandleClosedEvent;
import ai.tradepilot.marketdata.CandleRepository;
import ai.tradepilot.marketdata.InstrumentCatalog;
import ai.tradepilot.risk.sizing.PositionSizer;
import ai.tradepilot.signal.SignalSettings;
import ai.tradepilot.signal.decision.Decision;
import ai.tradepilot.signal.decision.DecisionRepository;
import ai.tradepilot.signal.decision.SignalCreatedEvent;
import ai.tradepilot.signal.hours.HourTradeRepository.Results;
import ai.tradepilot.signal.hours.HourTradeRepository.Switch;
import ai.tradepilot.signal.hours.HourTrader.RuleState;
import ai.tradepilot.signal.pipeline.MarketHours;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.TreeMap;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Unit tests of {@link HourTrader} and {@link HourPractice}: gold at 4,000 on a Tuesday night. */
class HourTraderTest {

  private static final String GOLD = "XAUTUSD";
  private static final LocalDate TUESDAY = LocalDate.of(2027, 1, 5);

  /** 17:55 in New York. */
  private static final Instant START = Instant.parse("2027-01-05T22:55:00Z");

  private final HourTradeRepository repository = mock(HourTradeRepository.class);
  private final CandleRepository candles = mock(CandleRepository.class);
  private final InstrumentCatalog instruments = mock(InstrumentCatalog.class);
  private final ExchangeGateway exchange = mock(ExchangeGateway.class);
  private final MarketHours hours = mock(MarketHours.class);
  private final DecisionRepository decisions = mock(DecisionRepository.class);
  private final List<Object> published = new ArrayList<>();
  private final TreeMap<Instant, Candle> stored = new TreeMap<>();
  private Instant now = START.plusSeconds(15);
  private HourTrader trader;

  @BeforeEach
  void setUp() {
    when(repository.findSwitch()).thenReturn(Optional.of(new Switch(true, false, START)));
    results("0");
    when(exchange.isTestnet()).thenReturn(true);
    when(hours.closedReason(any(), any())).thenReturn(Optional.empty());
    when(decisions.save(any())).thenAnswer(c -> c.getArgument(0));
    when(instruments.get(GOLD))
        .thenReturn(
            new Instrument(
                1,
                GOLD,
                "perpetual_futures",
                new BigDecimal("0.01"),
                new BigDecimal("0.001"),
                true));
    when(candles.findRange(any(), any(), any(), any()))
        .thenAnswer(c ->
            GOLD.equals(c.getArgument(0)) && c.getArgument(1) == Timeframe.M5
                ? List.copyOf(
                    stored.subMap(c.<Instant>getArgument(2), c.<Instant>getArgument(3)).values())
                : List.of());
    Clock clock = new MovingClock();
    trader =
        new HourTrader(
            repository,
            new HourTradeSettings(false, null, null, 0),
            new HourPractice(candles, clock),
            instruments,
            exchange,
            hours,
            new PositionSizer(),
            SignalSettings.defaults(),
            decisions,
            published::add,
            clock);
    put(START.minus(Duration.ofMinutes(60)), "4000");
  }

  @Test
  void aDriftDuringThePauseIsTradedBack() {
    close("4008");

    Decision d = signal().orElseThrow();
    assertThat(d.signal().setupType()).isEqualTo(SetupType.GOLD_NIGHT_RETURN);
    assertThat(d.signal().direction()).isEqualTo(Direction.SHORT);
    assertThat(d.signal().levels().entry()).isEqualByComparingTo("4007.20");
    assertThat(d.signal().levels().stop()).isEqualByComparingTo("4020.02");
    assertThat(d.signal().levels().target3()).isEqualByComparingTo("3983.95");
    assertThat(d.signal().size().riskAmount())
        .isLessThanOrEqualTo(SignalSettings.defaults().referenceEquity().movePointLeft(2));
    assertThat(d.judgement().summary()).contains("+0.20%");
    assertThat(d.candleOpenTime().plus(Duration.ofMinutes(1))).isEqualTo(now);
    assertThat(trader.state().note()).contains("A sell was passed on");
  }

  @Test
  void aSmallDriftIsLeftAlone() {
    close("4001");
    assertSkipped("hardly moved");
  }

  @Test
  void aCloseSeenLateStartsNothing() {
    now = START.plusSeconds(600);
    close("4008");
    assertSkipped("asleep");
  }

  @Test
  void onlyItsOwnHourAndNightsCount() {
    event(put(START, "4020"));
    event(put(Instant.parse("2027-01-08T22:50:00Z"), "4020"));
    assertThat(published).isEmpty();
    assertThat(trader.state().note()).isNull();
  }

  @Test
  void saysWhyAChanceWasNotTaken() {
    when(exchange.isTestnet()).thenReturn(false);
    close("4008");
    assertSkipped("only runs on the testnet");
    when(exchange.isTestnet()).thenReturn(true);
    when(hours.closedReason(any(), any())).thenReturn(Optional.of("Holiday guard"));
    close("4008");
    assertSkipped("Holiday guard");
    when(hours.closedReason(any(), any())).thenReturn(Optional.empty());
    when(repository.marketTaken(GOLD)).thenReturn(true);
    close("4008");
    assertSkipped("another gold trade is running");
    stored.clear();
    close("4008");
    assertSkipped("price it needs is missing");
  }

  @Test
  void parksItselfAfterLosingTooMuch() {
    results("-3.1");
    close("4008");
    assertSkipped("Switched off");
    verify(repository).save(argThat(s -> !s.enabled() && s.parkedItself()));
  }

  @Test
  void practisesOnFinishedNightsWithCompletePrices() {
    put(START.minus(Duration.ofMinutes(5)), "4008");
    for (int i = 0; i < 7; i++) {
      put(START.plus(Duration.ofMinutes(5L * i)), "4008");
    }
    put(START.plus(Duration.ofMinutes(30)), "4000");
    now = START.plus(Duration.ofMinutes(34));
    assertThat(gold().latest()).isEmpty();

    now = START.plus(Duration.ofMinutes(35));
    RuleState done = gold();
    assertThat(done.trades()).isEqualTo(1);
    assertThat(done.won()).isEqualTo(1);
    assertThat(done.totalPct()).isCloseTo(0.1996 - 0.034, within(1e-4));
    assertThat(done.latest())
        .singleElement()
        .satisfies(d -> assertThat(d.day()).isEqualTo(TUESDAY));
    assertThat(done.next()).isEqualTo(START.plus(Duration.ofDays(1)));

    // Once worked out it stays; a night with a missing candle is never counted.
    stored.remove(START.plus(Duration.ofMinutes(10)));
    assertThat(gold().trades()).isEqualTo(1);
  }

  /** The gold rule's practice. */
  private RuleState gold() {
    return trader.state().rules().getFirst();
  }

  /** The candle that ends at the rule's hour closes at a price. */
  private void close(String price) {
    event(put(START.minus(Duration.ofMinutes(5)), price));
  }

  /** Stores a flat 5 minute candle. */
  private Candle put(Instant open, String price) {
    BigDecimal p = new BigDecimal(price);
    Candle c = new Candle(GOLD, Timeframe.M5, open, p, p, p, p, BigDecimal.ONE);
    stored.put(open, c);
    return c;
  }

  /** Announces a candle at the time now. */
  private void event(Candle c) {
    trader.onCandleClosed(CandleClosedEvent.seen(c, now, Duration.ofMinutes(2)));
  }

  private void results(String r) {
    when(repository.resultsSince(any()))
        .thenReturn(new Results(5, 2, BigDecimal.ZERO, new BigDecimal(r)));
  }

  private Optional<Decision> signal() {
    return published.stream()
        .filter(SignalCreatedEvent.class::isInstance)
        .map(e -> ((SignalCreatedEvent) e).decision())
        .findFirst();
  }

  private void assertSkipped(String why) {
    assertThat(published).isEmpty();
    assertThat(trader.state().note()).contains(why);
  }

  /** A clock the test moves. */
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
