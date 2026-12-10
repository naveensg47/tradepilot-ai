package ai.tradepilot.analysis.indicator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import ai.tradepilot.analysis.TestCandles;
import ai.tradepilot.common.domain.Candle;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Unit tests for the ta4j adapter. */
class IndicatorCalculatorTest {

  private final IndicatorCalculator calculator =
      new IndicatorCalculator(IndicatorSettings.defaults());

  @Test
  void computesSensibleValuesOnARisingMarket() {
    List<Candle> candles = TestCandles.fromPath(400, i -> 100 + i * 0.5, 0.1);

    IndicatorSeries series = calculator.calculate(candles);
    IndicatorSnapshot s = series.snapshotAt(series.lastIndex());

    assertThat(s.close()).isCloseTo(299.5, within(0.01));
    assertThat(s.ema20()).isGreaterThan(s.ema50());
    assertThat(s.ema50()).isGreaterThan(s.ema200());
    assertThat(s.ema50SlopePct()).isPositive();
    assertThat(s.rsi14()).isGreaterThan(70);
    assertThat(s.plusDi14()).isGreaterThan(s.minusDi14());
    assertThat(s.atr14()).isPositive();
    assertThat(s.swingHigh()).isGreaterThan(s.swingLow());
    assertThat(s.atrPercentile()).isBetween(0.0, 100.0);
  }

  @Test
  void findsTheSwingPointsAroundTheCloseWithoutLookingAhead() {
    // A wave of period ~31 candles: swing highs near 110, swing lows near 90.
    List<Candle> candles = TestCandles.fromPath(400, i -> 100 + 10 * Math.sin(i / 5.0), 0.1);
    IndicatorSeries full = calculator.calculate(candles);
    int at = 380;
    IndicatorSnapshot s = full.snapshotAt(at);

    assertThat(s.pivotLow()).isPositive().isLessThan(s.close());
    assertThat(s.pivotHigh()).isGreaterThan(s.close());
    assertThat(s.resistance() == 0 || s.resistance() > s.close()).isTrue();
    assertThat(s.support() == 0 || s.support() < s.close()).isTrue();
    assertThat(s.pivotLow()).isGreaterThanOrEqualTo(s.swingLow());

    IndicatorSnapshot prefix = calculator.calculate(candles.subList(0, at + 1)).snapshotAt(at);
    assertThat(prefix.pivotLow()).isEqualTo(s.pivotLow());
    assertThat(prefix.resistance()).isEqualTo(s.resistance());
    assertThat(prefix.support()).isEqualTo(s.support());
  }

  @Test
  void refusesTooShortHistory() {
    List<Candle> candles = TestCandles.fromPath(100, i -> 100, 0.1);

    assertThatThrownBy(() -> calculator.calculate(candles))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("at least 300");
  }
}
