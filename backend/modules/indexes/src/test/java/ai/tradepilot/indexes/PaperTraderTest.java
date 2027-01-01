package ai.tradepilot.indexes;

import static org.assertj.core.api.Assertions.assertThat;

import ai.tradepilot.indexes.PaperTrade.ExitReason;
import ai.tradepilot.workshop.PlayedTrade;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.DoubleUnaryOperator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Plays made-up days minute by minute through {@link PaperTrader}. */
class PaperTraderTest {

  private static final LocalDate FRIDAY = Fixtures.FRIDAY;
  private static final LocalDate MONDAY = FRIDAY.plusDays(3);
  private static final LocalDate TUESDAY = FRIDAY.plusDays(4);

  private final List<Candle> minutes = new ArrayList<>();
  private final List<Candle> vix = new ArrayList<>();
  private final List<Candle> days = new ArrayList<>();
  private final MemoryPaperTrades repository = new MemoryPaperTrades();
  private final MovingClock clock = new MovingClock();
  private final Map<PaperType, AdoptedIndexStrategies.Adopted> picked =
      new EnumMap<>(PaperType.class);
  private PaperTrader trader;

  /** A feed that shows only what had happened by the clock's time. */
  @BeforeEach
  void setUp() {
    for (DayBar day : Fixtures.quietBefore(MONDAY)) {
      Instant start = day.day().atStartOfDay(TradingDays.INDIA).toInstant();
      days.add(new Candle(start, 25_000, 25_100, 24_900, 25_000));
    }
    day(FRIDAY, m -> 25_000 + m % 2);
    IndexCandles feed =
        (symbol, interval) ->
            (interval == CandleInterval.D1
                    ? days
                    : IndexSeries.joined(symbol.equals("^NSEI") ? minutes : vix, interval))
                .stream().filter(c -> !c.start().isAfter(clock.instant())).toList();
    trader =
        new PaperTrader(
            feed,
            Fixtures.settings(),
            PaperFixtures.options(),
            repository,
            clock,
            (market, type) -> Optional.ofNullable(picked.get(type)));
  }

  @Test
  void tradesAPickedStrategyInsteadOfTheBuiltInRuleAndAsItsReplayDid() {
    IndexStrategy strategy =
        new IndexStrategy(
            "NIFTY50",
            PaperType.SCALP,
            CandleInterval.M5,
            IndexSetup.DAY_BEFORE,
            Map.of(),
            IndexPlay.BUY_OPTION,
            2,
            4,
            60);
    PaperTrade.By by = new PaperTrade.By("abc", "Copper Falcon");
    picked.put(PaperType.SCALP, new AdoptedIndexStrategies.Adopted(by, strategy));
    day(MONDAY, m -> 25_000 + m);
    play(MONDAY, LocalTime.of(9, 15), LocalTime.of(15, 40));

    List<PaperTrade> scalps = of(PaperType.SCALP);
    assertThat(scalps).hasSize(1);
    PaperTrade live = scalps.getFirst();
    assertThat(live.by()).isEqualTo(by);
    assertThat(live.strategy()).isEqualTo("Copper Falcon");
    assertThat(live.exitReason()).isEqualTo(ExitReason.TARGET);
    assertThat(of(PaperType.INTRADAY)).isNotEmpty().allMatch(t -> t.by() == null);

    IndexSeries series =
        new IndexSeries(
            CandleInterval.M5,
            IndexSeries.joined(minutes, CandleInterval.M5),
            days,
            IndexSeries.joined(vix, CandleInterval.M5));
    List<PlayedTrade> replay =
        OptionReplay.play(
            series,
            strategy.setup().signals(strategy.params(), series),
            strategy,
            65,
            new OptionDesk(PaperFixtures.options(), new TradingDays(Set.of())),
            0);
    assertThat(replay).hasSize(1);
    PlayedTrade past = replay.getFirst();
    assertThat(past.direction()).isEqualTo(1);
    assertThat(past.ended()).isEqualTo("TARGET");
    assertThat(Duration.between(past.openedAt(), live.openedAt()).abs())
        .isLessThan(Duration.ofMinutes(2));
    assertThat(Duration.between(past.closedAt(), live.closedAt()).abs())
        .isLessThan(Duration.ofMinutes(6));
    assertThat(past.r())
        .isCloseTo(
            live.net().doubleValue() / live.maxLoss().doubleValue(),
            org.assertj.core.data.Offset.offset(0.03));
  }

  @Test
  void opensAPickedSwingInTheMorningAfterItsSignal() {
    picked.put(
        PaperType.SWING,
        new AdoptedIndexStrategies.Adopted(
            new PaperTrade.By("abc", "Deep Camel"),
            new IndexStrategy(
                "NIFTY50",
                PaperType.SWING,
                CandleInterval.D1,
                IndexSetup.QUIET_DAY,
                Map.of("days", 4),
                IndexPlay.BUY_SPREAD,
                1,
                2,
                0)));
    // Thursday was quiet, Friday closed above its high.
    replaceDay(days.size() - 2, 25_000, 25_020, 24_980, 25_000);
    replaceDay(days.size() - 1, 25_000, 25_100, 24_990, 25_080);
    day(MONDAY, m -> 25_090);
    play(MONDAY, LocalTime.of(9, 10), LocalTime.of(15, 30));
    PaperTrade swing = of(PaperType.SWING).getFirst();
    assertThat(of(PaperType.SWING)).hasSize(1);
    assertThat(swing.side()).isEqualTo(Side.BUY);
    assertThat(swing.strategy()).isEqualTo("Deep Camel");
    assertThat(swing.openedAt()).isBefore(at(MONDAY, LocalTime.of(9, 20)));
  }

  /** Changes one of the earlier days. */
  private void replaceDay(int i, double open, double high, double low, double close) {
    days.set(i, new Candle(days.get(i).start(), open, high, low, close));
  }

  @Test
  void followsARisingDayWithScalpsAndSpreads() {
    day(MONDAY, m -> 25_000 + m);
    play(MONDAY, LocalTime.of(9, 15), LocalTime.of(15, 40));

    List<PaperTrade> scalps = of(PaperType.SCALP);
    assertThat(scalps).isNotEmpty().allMatch(t -> t.side() == Side.BUY && !t.open());
    assertThat(scalps.getFirst().legs()).hasSize(1);
    assertThat(scalps.getFirst().legs().getFirst().call()).isTrue();
    for (int i = 1; i < scalps.size(); i++) {
      assertThat(scalps.get(i).openedAt()).isAfterOrEqualTo(scalps.get(i - 1).closedAt());
    }

    List<PaperTrade> spreads = of(PaperType.INTRADAY);
    assertThat(spreads).hasSize(5).allMatch(t -> t.exitReason() == ExitReason.TIME);
    PaperTrade first = spreads.getFirst();
    assertThat(first.legs()).extracting(OptionLeg::side).containsExactly(Side.SELL, Side.BUY);
    assertThat(first.legs()).noneMatch(OptionLeg::call);
    assertThat(first.legs().getFirst().expiry()).isEqualTo(TUESDAY);
    assertThat(first.net()).isPositive();
    assertThat(first.closedAt()).isEqualTo(at(MONDAY, LocalTime.of(15, 10)));
  }

  @Test
  void neverLosesMoreThanItSaid() {
    // Up in the morning, then a crash far beyond both strikes.
    day(MONDAY, m -> m < 120 ? 25_000 + m : 25_120 - 10 * (m - 120));
    play(MONDAY, LocalTime.of(9, 15), LocalTime.of(15, 40));

    PaperTrade worst = of(PaperType.INTRADAY).getFirst();
    assertThat(worst.side()).isEqualTo(Side.BUY);
    assertThat(worst.gross()).isNegative();
    // The gap between prices when closing comes on top of the spread's own limit.
    assertThat(worst.gross().negate().doubleValue())
        .isLessThan(worst.maxLoss().doubleValue() * 1.05);
  }

  @Test
  void stopsAScalpThatTurns() {
    day(MONDAY, m -> m < 21 ? 25_000 + 2 * m : 25_040 - 3 * (m - 20));
    play(MONDAY, LocalTime.of(9, 15), LocalTime.of(9, 50));

    PaperTrade scalp = of(PaperType.SCALP).getFirst();
    assertThat(scalp.exitReason()).isEqualTo(ExitReason.STOP);
    assertThat(scalp.net()).isNegative();
  }

  @Test
  void opensNothingOnAnOldSignalOrOldPrices() {
    day(MONDAY, m -> 25_000 + m);
    // The feed stands still at 10:20 while the clock runs on.
    Instant stuck = at(MONDAY, LocalTime.of(10, 20));
    minutes.removeIf(c -> c.start().isAfter(stuck));
    play(MONDAY, LocalTime.of(10, 24), LocalTime.of(11, 0));
    assertThat(repository.trades).isEmpty();
  }

  @Test
  void endsATradeThatRanOutWhileTheAppWasOff() {
    day(MONDAY, m -> 25_000 + m);
    play(MONDAY, LocalTime.of(10, 15), LocalTime.of(10, 30));
    assertThat(of(PaperType.INTRADAY)).hasSize(1).allMatch(PaperTrade::open);

    day(TUESDAY, m -> 20_000);
    play(TUESDAY, LocalTime.of(9, 20), LocalTime.of(9, 21));

    PaperTrade trade = of(PaperType.INTRADAY).getFirst();
    assertThat(trade.closedAt()).isEqualTo(at(MONDAY, LocalTime.of(15, 10)));
    assertThat(trade.exitIndex())
        .isBetween(new java.math.BigDecimal("25350"), new java.math.BigDecimal("25356"));
  }

  @Test
  void holdsASwingToExpiryAtTheAverageOfTheLastHalfHour() {
    day(MONDAY, m -> 25_050);
    play(MONDAY, LocalTime.of(14, 58), LocalTime.of(15, 30));
    PaperTrade swing = of(PaperType.SWING).getFirst();
    assertThat(swing.side()).isEqualTo(Side.BUY);
    assertThat(swing.legs()).extracting(OptionLeg::strike).containsExactly(25_050, 25_550);
    assertThat(swing.stopIndex()).isEqualByComparingTo("24850");

    day(TUESDAY, m -> m < 345 ? 25_050 : m % 2 == 0 ? 25_200 : 25_220);
    play(TUESDAY, LocalTime.of(9, 15), LocalTime.of(15, 40));

    PaperTrade ended = of(PaperType.SWING).getFirst();
    assertThat(ended.exitReason()).isEqualTo(ExitReason.EXPIRY);
    assertThat(ended.exitIndex()).isEqualByComparingTo("25210");
    assertThat(ended.legs().getFirst().last()).isEqualByComparingTo("160");
    assertThat(ended.legs().getLast().last()).isEqualByComparingTo("0");
  }

  @Test
  void waitsForThePriceOfTheExpiryDay() {
    day(MONDAY, m -> 25_050);
    play(MONDAY, LocalTime.of(15, 0), LocalTime.of(15, 30));
    // Wednesday, and the feed still has nothing for Tuesday: an older price must not end it.
    play(TUESDAY.plusDays(1), LocalTime.of(8, 0), LocalTime.of(8, 1));
    assertThat(of(PaperType.SWING)).allMatch(PaperTrade::open);
  }

  /** Trades of one kind, oldest first. */
  private List<PaperTrade> of(PaperType type) {
    return repository.trades.stream().filter(t -> t.type() == type).toList();
  }

  /** Lets the app look twice a minute, as it does. */
  private void play(LocalDate day, LocalTime from, LocalTime to) {
    Instant end = at(day, to);
    for (Instant now = at(day, from); !now.isAfter(end); now = now.plusSeconds(30)) {
      clock.now = now;
      trader.refresh();
    }
  }

  /** Adds a day of minutes; the price depends on the minute since 9:15. */
  private void day(LocalDate day, DoubleUnaryOperator price) {
    for (int m = 0; m < 375; m++) {
      Instant start = at(day, TradingDays.OPEN).plus(Duration.ofMinutes(m));
      double open = price.applyAsDouble(m);
      double close = price.applyAsDouble(m + 1);
      minutes.add(
          new Candle(start, open, Math.max(open, close) + 1, Math.min(open, close) - 1, close));
      vix.add(new Candle(start, 14, 14, 14, 14));
    }
  }

  /** A moment in India. */
  private static Instant at(LocalDate day, LocalTime time) {
    return day.atTime(time).atZone(TradingDays.INDIA).toInstant();
  }

  /** A clock the test moves. */
  private static final class MovingClock extends Clock {
    private Instant now;

    @Override
    public Instant instant() {
      return now;
    }

    @Override
    public ZoneId getZone() {
      return ZoneOffset.UTC;
    }

    @Override
    public Clock withZone(ZoneId zone) {
      return this;
    }
  }
}
