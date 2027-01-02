package ai.tradepilot.indexes;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import ai.tradepilot.common.domain.HardDay;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.DoubleUnaryOperator;
import org.junit.jupiter.api.Test;

/** A past day is traded with what was known at each moment, and nothing else (ADR-0200). */
class IndexPastDaysTest {

  private static final LocalDate MONDAY = Fixtures.FRIDAY.plusDays(3);
  private static final LocalDate TUESDAY = MONDAY.plusDays(1);
  private static final LocalDate WEDNESDAY = MONDAY.plusDays(2);
  private static final DoubleUnaryOperator RISING = m -> 25_000 + m;

  private static final LocalDate CRASH = LocalDate.of(2020, 3, 23);

  private final List<Candle> minutes = new ArrayList<>();
  private final List<Candle> days = new ArrayList<>();

  private AdoptedIndexStrategies adopted = AdoptedIndexStrategies.NONE;

  @Test
  void theRulesTradeTheDayAndLaterDaysChangeNothingInIt() {
    List<PaperTrade> calm = played(RISING, m -> 25_375);
    List<PaperTrade> crash = played(RISING, m -> 20_000);

    assertThat(calm).filteredOn(t -> t.type() == PaperType.SCALP).isNotEmpty();
    assertThat(calm).filteredOn(t -> t.type() == PaperType.INTRADAY).hasSize(5);
    assertThat(calm).filteredOn(t -> t.type() == PaperType.SWING).hasSize(1);
    // The swing runs into the crash; everything that ended on the day is the same.
    assertThat(crash.stream().filter(t -> t.type() != PaperType.SWING))
        .isEqualTo(calm.stream().filter(t -> t.type() != PaperType.SWING).toList());
    assertThat(swing(crash).net()).isNegative();
    assertThat(swing(crash).entryIndex()).isEqualTo(swing(calm).entryIndex());
  }

  @Test
  void theFactsHoldNothingOfWhatCameLater() {
    Instant noon = at(MONDAY, LocalTime.NOON);
    String before = facts(RISING, noon);
    String crash = facts(m -> m <= 165 ? RISING.applyAsDouble(m) : 20_000, noon);

    assertThat(crash).isEqualTo(before);
    assertThat(before)
        .contains("Now: Mon 12:00", "Price now: 25165.00", "Weekly options expire Tue 5 Jan")
        .contains("Previous day: high 25100.00")
        .doesNotContain("Mon 12:00: 2", "Mon 4 Jan:");
  }

  @Test
  void aPlanStartsAMinuteLaterAndABadOneIsRefusedWithTheReason() {
    IndexPastDays past = past(RISING, m -> 25_375);
    PastTape tape = past.load("NIFTY50", MONDAY);
    DayPlan good = plan(PaperType.INTRADAY, LocalTime.of(10, 30), 24_990, 25_200);
    DayPlan again = plan(PaperType.INTRADAY, LocalTime.of(10, 45), 24_990, 25_300);
    DayPlan passed = plan(PaperType.SCALP, LocalTime.of(11, 0), 25_060, 25_090);
    DayPlan tight = plan(PaperType.SCALP, LocalTime.of(11, 30), 25_134, 25_200);
    DayPlan late = plan(PaperType.SCALP, LocalTime.of(15, 15), 25_300, 25_400);

    IndexPastDays.Played played = past.plans(tape, List.of(late, good, again, passed, tight));

    assertThat(played.trades()).hasSize(1);
    PaperTrade trade = played.trades().getFirst();
    assertThat(trade.openedAt()).isEqualTo(at(MONDAY, LocalTime.of(10, 31)));
    assertThat(trade.entryIndex()).isEqualByComparingTo("25076");
    assertThat(trade.exitReason()).isEqualTo(PaperTrade.ExitReason.TARGET);
    assertThat(trade.net()).isPositive();
    assertThat(played.refused()).containsOnlyKeys(again, passed, tight, late);
    assertThat(played.refused().get(passed)).contains("already passed");
    assertThat(played.refused().get(tight)).contains("inside the normal");
    assertThat(played.refused().get(late)).contains("Too late");
  }

  @Test
  void aTradeClosedByHandEndsAMinuteLaterAndNotTwice() {
    IndexPastDays past = past(RISING, m -> 25_375);
    DayPlan closed = byHand(LocalTime.of(10, 30), 25_300, LocalTime.of(11, 0));
    DayPlan next = byHand(LocalTime.of(11, 30), 25_160, LocalTime.of(14, 0));

    List<PaperTrade> trades =
        past.plans(past.load("NIFTY50", MONDAY), List.of(closed, next)).trades();

    assertThat(trades).hasSize(2);
    assertThat(trades.getFirst().exitReason()).isEqualTo(PaperTrade.ExitReason.HAND);
    assertThat(trades.getFirst().closedAt()).isEqualTo(at(MONDAY, LocalTime.of(11, 1)));
    assertThat(trades.getLast().exitReason())
        .as("the target came first")
        .isEqualTo(PaperTrade.ExitReason.TARGET);
  }

  private static DayPlan byHand(LocalTime time, double target, LocalTime close) {
    return new DayPlan(
        at(MONDAY, time), PaperType.INTRADAY, Side.BUY, 24_990, target, "Mine.", at(MONDAY, close));
  }

  @Test
  void anAdoptedStrategyTakesThePlaceOfTheBuiltInRule() {
    List<PaperType> asked = new ArrayList<>();
    adopted =
        (market, type) -> {
          asked.add(type);
          return java.util.Optional.empty();
        };
    past(RISING, m -> 25_375).plans(past(RISING, m -> 25_375).load("NIFTY50", MONDAY), List.of());
    assertThat(asked).as("plans are not the strategies' business").isEmpty();

    assertThat(played(RISING, m -> 25_375)).isNotEmpty();
    assertThat(asked).contains(PaperType.SCALP, PaperType.INTRADAY, PaperType.SWING);
  }

  @Test
  void longerCandlesAreHeldBackUntilTheyHaveClosed() {
    Candle five = new Candle(at(MONDAY, LocalTime.of(11, 0)), 1, 2, 0, 1);
    ReplayClock clock = new ReplayClock(at(MONDAY, LocalTime.of(11, 4)));
    IndexCandles seen =
        past(RISING, m -> 25_375)
            .load("NIFTY50", MONDAY)
            .until(clock, (symbol, interval) -> List.of(five));
    assertThat(seen.candles("^NSEI", CandleInterval.M5)).isEmpty();
    clock.to(at(MONDAY, LocalTime.of(11, 5)));
    assertThat(seen.candles("^NSEI", CandleInterval.M5)).containsExactly(five);
  }

  @Test
  void theHardestDayOfAllIsReplayedFromTheArchiveWithItsHolidaysAndHalt() {
    IndexPastDays past = past(RISING, m -> 25_375);
    assertThat(past.hardest("NIFTY50"))
        .isSortedAccordingTo(Comparator.comparingDouble(HardDay::rangePct).reversed())
        .hasSizeGreaterThan(new HardDayArchive().days("NIFTY50").size());
    assertThat(past.hardest("NIFTY50"))
        .anySatisfy(d -> {
          assertThat(d.day()).isEqualTo(CRASH);
          assertThat(d.movePct()).isCloseTo(-13, org.assertj.core.data.Offset.offset(0.5));
        });
    assertThat(new HardDayArchive().days("SENSEX")).isEmpty();

    PastTape tape = past.load("NIFTY50", CRASH);
    assertThat(tape.vix().getLast().close()).isEqualTo(67.1);
    assertThat(tape.today()).noneMatch(c -> c.start().equals(at(CRASH, LocalTime.of(10, 20))));
    List<PaperTrade> trades = past.rules(tape);
    assertThat(trades).isNotEmpty();
    assertThat(trades).noneMatch(t -> halted(t.openedAt()));
  }

  @Test
  void theOptionsOfATradeMoveMinuteByMinuteAndEndAtItsResult() {
    IndexPastDays past = past(RISING, m -> 25_375);
    PastTape tape = past.load("NIFTY50", MONDAY);
    for (PaperTrade trade : past.rules(tape)) {
      List<OptionPath.Minute> path = past.path(tape, trade).minutes();

      assertThat(path).isSortedAccordingTo(Comparator.comparing(OptionPath.Minute::at));
      assertThat(path.getFirst().at()).isEqualTo(trade.openedAt());
      assertThat(path).allSatisfy(p -> assertThat(p.prices()).hasSameSizeAs(trade.legs()));
      if (trade.type() == PaperType.SWING) {
        assertThat(path.getLast().at()).isEqualTo(at(MONDAY, TradingDays.CLOSE));
      } else {
        assertThat(path.getLast().at()).isEqualTo(trade.closedAt());
        assertThat(path.getLast().net()).isEqualByComparingTo(trade.net());
      }
    }
  }

  @Test
  void aPathHoldsNothingOfWhatCameLater() {
    PaperTrade bought = swing(played(RISING, m -> 25_375));
    IndexPastDays calm = past(RISING, m -> 25_375);
    OptionPath before = calm.path(calm.load("NIFTY50", MONDAY), bought);
    IndexPastDays crash = past(RISING, m -> 20_000);

    assertThat(crash.path(crash.load("NIFTY50", MONDAY), bought)).isEqualTo(before);
  }

  @Test
  void theChainFollowsTheDayAndOnAnExpiryDayShowsTheNextWeekToo() {
    IndexPastDays past = past(RISING, m -> 25_375);
    List<PastChain> monday = past.chains(past.load("NIFTY50", MONDAY));
    assertThat(monday).hasSize(1);
    PastChain chain = monday.getFirst();
    assertThat(chain.expiry()).isEqualTo(TUESDAY);
    assertThat(chain.steps()).hasSize(75);
    assertThat(chain.before().at()).isEqualTo(at(Fixtures.FRIDAY, TradingDays.CLOSE));
    int middle = chain.strikes().indexOf(25_200);
    PastChain.Step open = chain.steps().getFirst();
    PastChain.Step close = chain.steps().getLast();
    assertThat(open.at()).isEqualTo(at(MONDAY, LocalTime.of(9, 20)));
    assertThat(close.calls().get(middle)).isGreaterThan(open.calls().get(middle));
    assertThat(close.puts().get(middle)).isLessThan(open.puts().get(middle));

    List<PastChain> tuesday = past.chains(past.load("NIFTY50", TUESDAY));
    assertThat(tuesday).extracting(PastChain::expiry).containsExactly(TUESDAY, TUESDAY.plusDays(7));
    // At the end of the expiry day only the worth at the strike is left.
    PastChain.Step end = tuesday.getFirst().steps().getLast();
    assertThat(end.calls().get(tuesday.getFirst().strikes().indexOf(25_300))).isEqualTo(75);
  }

  @Test
  void offersOnlyDaysThatAreOver() {
    IndexPastDays past = past(RISING, m -> 25_375);
    assertThat(past.days()).startsWith(TUESDAY, MONDAY, Fixtures.FRIDAY).doesNotContain(WEDNESDAY);
    assertThatThrownBy(() -> past.load("NIFTY50", WEDNESDAY))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> past.load("OTHER", MONDAY))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> past.load("NIFTY50", MONDAY.minusDays(7)))
        .isInstanceOf(IllegalStateException.class);
    PastTape tape = past.load("NIFTY50", MONDAY);
    assertThat(past.moments(tape, Duration.ofMinutes(30)))
        .hasSize(12)
        .startsWith(at(MONDAY, LocalTime.of(9, 30)))
        .endsWith(at(MONDAY, LocalTime.of(15, 0)));
    assertThat(past.chart(tape)).hasSize(75);
  }

  private static PaperTrade swing(List<PaperTrade> trades) {
    return trades.stream().filter(t -> t.type() == PaperType.SWING).findFirst().orElseThrow();
  }

  private static DayPlan plan(PaperType type, LocalTime time, double stop, double target) {
    return new DayPlan(at(MONDAY, time), type, Side.BUY, stop, target, "It rises.");
  }

  private String facts(DoubleUnaryOperator monday, Instant at) {
    IndexPastDays past = past(monday, m -> 25_375);
    return past.facts(past.load("NIFTY50", MONDAY), at);
  }

  private List<PaperTrade> played(DoubleUnaryOperator monday, DoubleUnaryOperator tuesday) {
    IndexPastDays past = past(monday, tuesday);
    return past.rules(past.load("NIFTY50", MONDAY));
  }

  /** Looked at on Wednesday morning, before trading. */
  private IndexPastDays past(DoubleUnaryOperator monday, DoubleUnaryOperator tuesday) {
    minutes.clear();
    days.clear();
    for (DayBar day : Fixtures.quietBefore(MONDAY)) {
      days.add(
          new Candle(
              day.day().atStartOfDay(TradingDays.INDIA).toInstant(),
              25_000,
              25_100,
              24_900,
              25_000));
    }
    day(Fixtures.FRIDAY, m -> 25_000 + m % 2);
    day(MONDAY, monday);
    day(TUESDAY, tuesday);
    List<Candle> index = List.copyOf(minutes);
    List<Candle> daily = List.copyOf(days);
    IndexCandles feed =
        new IndexCandles() {
          @Override
          public List<Candle> longest(String symbol, CandleInterval interval) {
            Instant start = CRASH.atStartOfDay(TradingDays.INDIA).toInstant();
            return List.of(new Candle(start, 67.1, 72, 67.1, 72));
          }

          @Override
          public List<Candle> candles(String symbol, CandleInterval interval) {
            return daily;
          }

          @Override
          public List<Candle> past(String symbol, Instant from, Instant to) {
            return index.stream()
                .filter(c -> !c.start().isBefore(from) && c.start().isBefore(to))
                .map(c -> symbol.equals("^NSEI") ? c : new Candle(c.start(), 14, 14, 14, 14))
                .toList();
          }
        };
    return new IndexPastDays(
        feed,
        Fixtures.settings(),
        PaperFixtures.options(),
        Clock.fixed(at(WEDNESDAY, LocalTime.of(8, 0)), ZoneOffset.UTC),
        adopted,
        new HardDayArchive());
  }

  /** Adds a day; the price depends on the minute since 9:15. */
  private void day(LocalDate day, DoubleUnaryOperator price) {
    for (int m = 0; m < 375; m++) {
      double open = price.applyAsDouble(m);
      double close = price.applyAsDouble(m + 1);
      Instant start = at(day, TradingDays.OPEN).plus(Duration.ofMinutes(m));
      minutes.add(
          new Candle(start, open, Math.max(open, close) + 1, Math.min(open, close) - 1, close));
    }
    if (!day.equals(Fixtures.FRIDAY)) {
      days.add(
          new Candle(day.atStartOfDay(TradingDays.INDIA).toInstant(), 25_000, 29_000, 20_000, 1));
    }
  }

  private static Instant at(LocalDate day, LocalTime time) {
    return day.atTime(time).atZone(TradingDays.INDIA).toInstant();
  }

  /** Whether trading was halted: from the third minute after the last price to the next price. */
  private static boolean halted(Instant at) {
    return at.isAfter(at(CRASH, LocalTime.of(10, 2)))
        && at.isBefore(at(CRASH, LocalTime.of(10, 42)));
  }
}
