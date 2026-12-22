package ai.tradepilot.analysis.levels;

import static org.assertj.core.api.Assertions.assertThat;

import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Timeframe;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Support and resistance read from 15 minute candles (ADR-0122). */
class LevelReaderTest {

  private static final Instant START = Instant.parse("2026-11-02T00:00:00Z");

  private final LevelReader reader = new LevelReader();

  /** Price swings between 90 and 110 every 24 hours, touching both ends each time. */
  private static List<Candle> range(int days) {
    List<Candle> candles = new ArrayList<>();
    double before = 100;
    for (int i = 0; i < days * 96; i++) {
      double close = 100 + 10 * Math.sin(2 * Math.PI * i / 96);
      candles.add(candle(i, before, close, 100));
      before = close;
    }
    return candles;
  }

  private static Candle candle(int i, double open, double close, double volume) {
    return candle(i, open, Math.max(open, close), Math.min(open, close), close, volume);
  }

  private static Candle candle(
      int i, double open, double high, double low, double close, double volume) {
    return new Candle(
        "XAUTUSD",
        Timeframe.M15,
        START.plus(Duration.ofMinutes(15L * i)),
        BigDecimal.valueOf(open),
        BigDecimal.valueOf(high),
        BigDecimal.valueOf(low),
        BigDecimal.valueOf(close),
        BigDecimal.valueOf(volume));
  }

  @Test
  void findsTheRangeEndsWithTheirRoom() {
    List<LevelOutlook> levels = reader.around(range(20), 100);

    LevelOutlook top = levels.stream().filter(LevelOutlook::resistance).findFirst().orElseThrow();
    LevelOutlook bottom = levels.stream().filter(l -> !l.resistance()).findFirst().orElseThrow();
    assertThat(top.price()).isBetween(109.5, 110.1);
    assertThat(bottom.price()).isBetween(89.9, 90.5);
    assertThat(top.state()).isEqualTo(LevelState.AHEAD);
    assertThat(top.nextBack()).as("the other end of the range").isEqualTo(bottom.price());
    assertThat(top.nextBeyond()).as("nothing known above").isZero();
  }

  @Test
  void aCloseThroughALevelIsAnUnprovenBreakWithItsVolume() {
    List<Candle> candles = range(20);
    int n = candles.size();
    double last = candles.getLast().close().doubleValue();
    candles.add(candle(n, last, 108, 100));
    candles.add(candle(n + 1, 108, 113, 300));

    LevelOutlook broken = nearest(reader.around(candles, 113), 110);

    assertThat(broken.state()).isEqualTo(LevelState.JUST_BROKEN);
    assertThat(broken.resistance()).as("it was tested from below").isTrue();
    assertThat(broken.volumeRatio()).isEqualTo(3.0);
    assertThat(broken.describe(113)).contains("closed above it", "not proven yet", "3.0x normal");
  }

  @Test
  void aPokeThatClosesBackIsAPossibleFakeBreakout() {
    List<Candle> candles = range(20);
    int n = candles.size();
    double last = candles.getLast().close().doubleValue();
    candles.add(candle(n, last, 108, 100));
    candles.add(candle(n + 1, 108, 112, 106, 106.5, 50));

    LevelOutlook poked = nearest(reader.around(candles, 106.5), 110);

    assertThat(poked.state()).isEqualTo(LevelState.POKED_BACK);
    assertThat(poked.describe(106.5)).contains("possible fake breakout", "0.5x normal");
  }

  @Test
  void aBreakThatComesBackIsAPokeToo() {
    List<Candle> candles = range(20);
    int n = candles.size();
    double last = candles.getLast().close().doubleValue();
    candles.add(candle(n, last, 108, 100));
    candles.add(candle(n + 1, 108, 113, 300));
    candles.add(candle(n + 2, 113, 107, 100));

    assertThat(nearest(reader.around(candles, 107), 110).state()).isEqualTo(LevelState.POKED_BACK);
  }

  @Test
  void aRangeThatAlwaysHoldsHasNoBreaks() {
    LevelHabits habits = reader.habits(range(60));

    assertThat(habits.days()).isEqualTo(60);
    assertThat(habits.tests()).isGreaterThan(20);
    assertThat(habits.withTrend().hits() + habits.againstTrend().hits()).isZero();
  }

  @Test
  void neverReadsCandlesThatCameLater() {
    List<Candle> full = range(20);
    int cut = 18 * 96 + 2; // two candles into an hour that is still open
    List<Candle> known = new ArrayList<>(full.subList(0, cut));
    List<LevelOutlook> before = reader.around(known, 101);

    // The unfinished hour must not become a level or move an average.
    Candle c = known.removeLast();
    known.add(candle(cut - 1, c.open().doubleValue(), 160, 40, c.close().doubleValue(), 100));
    List<LevelOutlook> after = reader.around(known, 101);

    assertThat(after).extracting(LevelOutlook::price).doesNotContain(160.0, 40.0);
    assertThat(after)
        .extracting(LevelOutlook::price)
        .isEqualTo(before.stream().map(LevelOutlook::price).toList());
  }

  @Test
  void tooLittleHistoryGivesNothing() {
    assertThat(reader.around(range(2), 100)).isEmpty();
    assertThat(reader.around(List.of(), 100)).isEmpty();
    assertThat(reader.habits(List.of()).describe(10)).isEmpty();
  }

  @Test
  void habitsReadAsPlainLinesInPoints() {
    LevelHabits habits =
        new LevelHabits(
            60,
            400,
            new LevelHabits.Share(100, 53),
            new LevelHabits.Share(100, 47),
            new LevelHabits.Share(200, 174),
            new LevelHabits.Share(100, 73),
            0.6,
            1.4);

    assertThat(habits.describe(10))
        .contains("broke 53%", "47%", "87% of the time on weak volume, 73% on strong")
        .contains("about 6.0 points", "by 14.0 or more");
  }

  /** The level closest to a price. */
  private static LevelOutlook nearest(List<LevelOutlook> levels, double price) {
    return levels.stream()
        .min(java.util.Comparator.comparingDouble(l -> Math.abs(l.price() - price)))
        .orElseThrow();
  }
}
