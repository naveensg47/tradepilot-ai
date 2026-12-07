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
  void refusesTooShortHistory() {
    List<Candle> candles = TestCandles.fromPath(100, i -> 100, 0.1);

    assertThatThrownBy(() -> calculator.calculate(candles))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("at least 300");
  }
}
