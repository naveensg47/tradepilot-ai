package ai.tradepilot.analysis.regime;

import static org.assertj.core.api.Assertions.assertThat;

import ai.tradepilot.analysis.TestCandles;
import ai.tradepilot.analysis.indicator.IndicatorCalculator;
import ai.tradepilot.analysis.indicator.IndicatorSettings;
import ai.tradepilot.common.domain.Candle;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Unit tests for the regime rules on synthetic markets. */
class RegimeClassifierTest {

  private final IndicatorCalculator calculator =
      new IndicatorCalculator(IndicatorSettings.defaults());
  private final RegimeClassifier classifier = new RegimeClassifier(RegimeSettings.defaults());

  @Test
  void steadyRiseIsTrendingUp() {
    List<Candle> candles =
        TestCandles.fromPath(400, i -> 100 * Math.pow(1.003, i) * (1 + 0.002 * Math.sin(i)), 0.15);

    RegimeAssessment assessment = classifier.classify(calculator.calculate(candles));

    assertThat(assessment.regime()).isEqualTo(MarketRegime.TRENDING_UP);
    assertThat(assessment.reason()).contains("ADX").contains("rising");
  }

  @Test
  void steadyFallIsTrendingDown() {
    List<Candle> candles =
        TestCandles.fromPath(400, i -> 1000 * Math.pow(0.997, i) * (1 + 0.002 * Math.sin(i)), 0.15);

    assertThat(classifier.classify(calculator.calculate(candles)).regime())
        .isEqualTo(MarketRegime.TRENDING_DOWN);
  }

  @Test
  void quietSidewaysMarketIsRanging() {
    // Wide swings first, then a long quiet range: bands are narrow compared with history.
    List<Candle> candles =
        TestCandles.fromPath(
            400, i -> 100 + (i < 250 ? 6 : 0.6) * Math.sin(i * 2 * Math.PI / 16), 0.1);

    RegimeAssessment assessment = classifier.classify(calculator.calculate(candles));

    assertThat(assessment.regime()).isEqualTo(MarketRegime.RANGING);
  }

  @Test
  void hugeCandleMakesTheMarketChaotic() {
    List<Candle> candles =
        new ArrayList<>(TestCandles.fromPath(399, i -> 100 * Math.pow(1.003, i), 0.15));
    double last = candles.getLast().close().doubleValue();
    candles.add(TestCandles.candle(399, last, last * 1.08, last * 0.97, last * 1.05));

    RegimeAssessment assessment = classifier.classify(calculator.calculate(candles));

    assertThat(assessment.regime()).isEqualTo(MarketRegime.CHAOTIC);
    assertThat(assessment.reason()).containsAnyOf("candle range", "percentile");
  }

  @Test
  void staysChaoticDuringTheCooldownAfterAShock() {
    List<Candle> candles =
        new ArrayList<>(TestCandles.fromPath(398, i -> 100 * Math.pow(1.003, i), 0.15));
    double price = candles.getLast().close().doubleValue();
    candles.add(TestCandles.candle(398, price, price * 1.08, price * 0.97, price * 1.05));
    double after = price * 1.05;
    candles.add(TestCandles.candle(399, after, after * 1.002, after * 0.998, after * 1.001));

    assertThat(classifier.classify(calculator.calculate(candles)).regime())
        .isEqualTo(MarketRegime.CHAOTIC);
  }

  @Test
  void classifyEachLabelsEveryCandleWithoutLookingAhead() {
    List<Candle> candles =
        TestCandles.fromPath(400, i -> 100 * Math.pow(1.003, i) * (1 + 0.002 * Math.sin(i)), 0.15);

    List<RegimeAssessment> all = classifier.classifyEach(calculator.calculate(candles));
    List<RegimeAssessment> cut =
        classifier.classifyEach(calculator.calculate(candles.subList(0, 300)));

    assertThat(all).hasSize(400);
    assertThat(all.getFirst()).isNull();
    assertThat(all.get(299)).isEqualTo(cut.get(299));
    assertThat(all.getLast().regime()).isEqualTo(MarketRegime.TRENDING_UP);
  }
}
