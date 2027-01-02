package ai.tradepilot.signal.multiday;

import static ai.tradepilot.signal.multiday.HourCandles.SETTINGS;
import static ai.tradepilot.signal.multiday.HourCandles.candle;
import static ai.tradepilot.signal.multiday.HourCandles.quiet;
import static org.assertj.core.api.Assertions.assertThat;

import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.signal.levels.TradeLevels;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** Unit tests of {@link MultiDayRule}: a quiet market between 95 and 105, then a breakout. */
class MultiDayRuleTest {

  @Test
  void needsFiftyDaysForTheTrend() {
    assertThat(SETTINGS.candlesNeeded()).isEqualTo(1201);
    List<Candle> tooFew = quiet();
    tooFew.set(tooFew.size() - 1, candle(tooFew.size() - 1, 100, 120, 99, 119));
    assertThat(MultiDayRule.breakout(tooFew, SETTINGS)).isEmpty();
  }

  @Test
  void onlyACloseBeyondTheFiveDayRangeCounts() {
    assertThat(with(100, 106, 94, 105)).isEmpty(); // Beyond both edges, but closed on the high.
    assertThat(with(100, 106, 99, 105.5)).contains(Direction.LONG);
    assertThat(with(100, 101, 94, 94.5)).contains(Direction.SHORT);
  }

  @Test
  void aHighOlderThanFiveDaysDoesNotMatter() {
    List<Candle> candles = quiet();
    int last = candles.size();
    candles.set(last - 121, candle(last - 121, 100, 150, 95, 100));
    candles.add(candle(last, 100, 106, 99, 105.5));
    assertThat(MultiDayRule.breakout(candles, SETTINGS)).contains(Direction.LONG);

    candles.set(last - 120, candle(last - 120, 100, 150, 95, 100));
    assertThat(MultiDayRule.breakout(candles, SETTINGS)).isEmpty();
  }

  @Test
  void aBreakoutAgainstTheTrendIsLeftAlone() {
    // Older hours traded at 130 pull the 50-day average above the 5-day range.
    List<Candle> candles = quiet();
    for (int hour = 0; hour < 600; hour++) {
      candles.set(hour, candle(hour, 130, 135, 125, 130));
    }
    int last = candles.size();
    assertThat(MultiDayRule.range(candles, SETTINGS).orElseThrow().high())
        .isEqualByComparingTo("115");
    candles.add(candle(last, 100, 106, 99, 105.5));
    assertThat(MultiDayRule.breakout(candles, SETTINGS)).isEmpty();

    candles.set(last, candle(last, 100, 101, 94, 94.5));
    assertThat(MultiDayRule.breakout(candles, SETTINGS)).contains(Direction.SHORT);

    candles.set(last, candle(last, 100, 117, 99, 116));
    assertThat(MultiDayRule.breakout(candles, SETTINGS)).contains(Direction.LONG);
  }

  @Test
  void putsTheStopOneDayRangeAwayAndTheTargetTwiceAsFar() {
    List<Candle> candles = quiet();
    candles.add(candle(candles.size(), 100, 105, 95, 100));
    BigDecimal range = MultiDayRule.dayRange(candles, SETTINGS);
    assertThat(range).isEqualByComparingTo("10");

    TradeLevels buy = levels(Direction.LONG, range);
    assertThat(buy.stop()).isEqualByComparingTo("96");
    assertThat(buy.target1()).isEqualByComparingTo("126");
    assertThat(buy.target3()).isEqualByComparingTo("126");
    assertThat(buy.rewardToRisk()).isEqualByComparingTo("2");

    TradeLevels sell = levels(Direction.SHORT, range);
    assertThat(sell.stop()).isEqualByComparingTo("116");
    assertThat(sell.target3()).isEqualByComparingTo("86");
  }

  @Test
  void roundsDistancesToTheTick() {
    TradeLevels levels = levels(Direction.LONG, new BigDecimal("10.1234"));
    assertThat(levels.stop()).isEqualByComparingTo("96"); // 10.1234 to the nearest 0.5 is 10.
  }

  @Test
  void joinsAMissedBreakoutWhileItsMoveStillRuns() {
    assertThat(after(candle(1201, 105, 107, 103, 104))).contains(Direction.LONG);
    // The stop (about 10 points) was touched, then the price came back.
    assertThat(after(candle(1201, 105, 106, 95, 104))).isEmpty();
    // The target (about 20 points) was reached.
    assertThat(after(candle(1201, 105, 126, 103, 106))).isEmpty();
    // More than half a stop behind the breakout price.
    assertThat(after(candle(1201, 105, 106, 99, 100))).isEmpty();
  }

  @Test
  void joinsNothingOlderThanADayOrAlreadyDealtWith() {
    List<Candle> candles = brokenOut();
    Candle breakout = candles.getLast();
    for (int hour = 1; hour <= 24; hour++) {
      candles.add(candle(1200 + hour, 105, 105.5, 104, 105));
    }
    assertThat(MultiDayRule.missed(candles, SETTINGS, null)).contains(Direction.LONG);
    assertThat(MultiDayRule.missed(candles, SETTINGS, breakout.openTime()))
        .contains(Direction.LONG);
    assertThat(MultiDayRule.missed(candles, SETTINGS, breakout.closeTime())).isEmpty();

    candles.add(candle(1225, 105, 105.5, 104, 105));
    assertThat(MultiDayRule.missed(candles, SETTINGS, null)).isEmpty();
  }

  /** Quiet candles and a breakout to 105.5. */
  private static List<Candle> brokenOut() {
    List<Candle> candles = quiet();
    candles.add(candle(candles.size(), 100, 106, 99, 105.5));
    return candles;
  }

  /** What can be joined when this candle follows a missed breakout. */
  private static Optional<Direction> after(Candle next) {
    List<Candle> candles = brokenOut();
    candles.add(next);
    return MultiDayRule.missed(candles, SETTINGS, null);
  }

  /** The breakout of one more candle after the quiet ones. */
  private static Optional<Direction> with(double open, double high, double low, double close) {
    List<Candle> candles = quiet();
    candles.add(candle(candles.size(), open, high, low, close));
    return MultiDayRule.breakout(candles, SETTINGS);
  }

  /** Levels of an entry at 106 with a tick of 0.5. */
  private static TradeLevels levels(Direction direction, BigDecimal range) {
    return MultiDayRule.levels(
        direction, new BigDecimal("106"), range, new BigDecimal("0.5"), SETTINGS);
  }
}
