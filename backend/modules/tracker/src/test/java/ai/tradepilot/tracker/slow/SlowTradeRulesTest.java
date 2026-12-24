package ai.tradepilot.tracker.slow;

import static ai.tradepilot.tracker.slow.SlowCandles.candle;
import static ai.tradepilot.tracker.slow.SlowCandles.flat;
import static org.assertj.core.api.Assertions.assertThat;

import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Direction;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Unit tests of {@link SlowTradeRules}: a quiet market between 95 and 105, then a breakout. */
class SlowTradeRulesTest {

  private static final SlowTradeSettings SETTINGS = SlowCandles.SETTINGS;
  private static final int NEEDED = SETTINGS.candlesNeeded();

  @Test
  void needsFourteenDaysOfFullDayRanges() {
    assertThat(NEEDED).isEqualTo(359);
    List<Candle> short1 = flat(NEEDED - 2);
    short1.add(candle(NEEDED - 2, 100, 120, 99, 119));
    assertThat(SlowTradeRules.breakout(short1, NEEDED - 2, SETTINGS)).isEmpty();
  }

  @Test
  void onlyACloseBeyondTheFiveDayRangeCounts() {
    List<Candle> candles = flat(NEEDED - 1);
    candles.add(candle(NEEDED - 1, 100, 106, 94, 105)); // touches beyond both, closes on the high
    assertThat(SlowTradeRules.breakout(candles, NEEDED - 1, SETTINGS)).isEmpty();

    candles.set(NEEDED - 1, candle(NEEDED - 1, 100, 106, 99, 105.5));
    assertThat(SlowTradeRules.breakout(candles, NEEDED - 1, SETTINGS)).contains(Direction.LONG);

    candles.set(NEEDED - 1, candle(NEEDED - 1, 100, 101, 94, 94.5));
    assertThat(SlowTradeRules.breakout(candles, NEEDED - 1, SETTINGS)).contains(Direction.SHORT);
  }

  @Test
  void anOlderHighThanFiveDaysDoesNotMatter() {
    List<Candle> candles = flat(NEEDED - 1);
    candles.set(NEEDED - 122, candle(NEEDED - 122, 100, 150, 95, 100));
    candles.add(candle(NEEDED - 1, 100, 106, 99, 105.5));
    assertThat(SlowTradeRules.breakout(candles, NEEDED - 1, SETTINGS)).contains(Direction.LONG);
  }

  @Test
  void entersAtTheNextOpenWithTheStopThreeDayRangesAway() {
    SlowTrade trade = opened(Direction.LONG);
    assertThat(trade.entry()).isEqualByComparingTo("106");
    assertThat(trade.dayRange()).isEqualByComparingTo("10");
    assertThat(trade.stop()).isEqualByComparingTo("76");
    assertThat(trade.target()).isEqualByComparingTo("121");

    SlowTrade sell = opened(Direction.SHORT);
    assertThat(sell.stop()).isEqualByComparingTo("136");
    assertThat(sell.target()).isEqualByComparingTo("91");
  }

  @Test
  void staysOpenBetweenItsLevels() {
    SlowTrade trade = opened(Direction.LONG);
    assertThat(SlowTradeRules.check(trade, candle(NEEDED, 106, 120, 77, 100), SETTINGS))
        .isSameAs(trade);
  }

  @Test
  void theTargetPaysHalfTheRiskLessCosts() {
    SlowTrade trade = opened(Direction.LONG);
    SlowTrade won = SlowTradeRules.check(trade, candle(NEEDED + 79, 125, 126, 120, 125), SETTINGS);
    assertThat(won.status()).isEqualTo(SlowTradeStatus.TARGET);
    assertThat(won.exitPrice()).isEqualByComparingTo("121"); // never better than the target
    // 80 hours held: 0.14% + 10 x 0.01% of 106 = 0.2544 points.
    assertThat(won.costPoints()).isEqualByComparingTo("0.2544");
    assertThat(won.resultPoints()).isEqualByComparingTo("14.7456");
    assertThat(won.resultR()).isEqualByComparingTo("0.4915");
  }

  @Test
  void theStopWinsWhenOneCandleTouchesBoth() {
    SlowTrade lost =
        SlowTradeRules.check(opened(Direction.SHORT), candle(NEEDED, 106, 137, 90, 100), SETTINGS);
    assertThat(lost.status()).isEqualTo(SlowTradeStatus.STOPPED);
    assertThat(lost.exitPrice()).isEqualByComparingTo("136");
  }

  @Test
  void aJumpOverTheStopCostsMore() {
    SlowTrade lost =
        SlowTradeRules.check(opened(Direction.LONG), candle(NEEDED + 1, 70, 71, 69, 70), SETTINGS);
    assertThat(lost.exitPrice()).isEqualByComparingTo("70");
    assertThat(lost.resultR().doubleValue()).isLessThan(-1.2);
  }

  /** A trade opened at 106 after a quiet market. */
  private static SlowTrade opened(Direction direction) {
    List<Candle> candles = flat(NEEDED);
    candles.add(candle(NEEDED, 106, 107, 105, 106));
    return SlowTradeRules.open(candles, NEEDED - 1, direction, SETTINGS);
  }
}
