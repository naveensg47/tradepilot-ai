package ai.tradepilot.signal.candidate;

import static org.assertj.core.api.Assertions.assertThat;

import ai.tradepilot.analysis.indicator.IndicatorSnapshot;
import ai.tradepilot.analysis.judge.SetupType;
import ai.tradepilot.analysis.regime.MarketRegime;
import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.common.domain.Timeframe;
import java.math.BigDecimal;
import java.time.Instant;
import org.junit.jupiter.api.Test;

/** Unit tests for the code setup detector (ADR-0029). */
class SetupDetectorTest {

  private final SetupDetector detector = new SetupDetector();

  @Test
  void dipToTheAverageThatClosesUpIsAPullbackBuyInAnUptrend() {
    // EMA20 96,000, ATR 400: the low (96,050) is within 0.25 ATR of the EMA20, close above open.
    var setup =
        detector.detect(
            MarketRegime.TRENDING_UP,
            candle(96100, 96400, 96050, 96300),
            snap(96300, 96000, 95500, 55, 0.6, 1.0, 0, 0),
            null);

    assertThat(setup).isPresent();
    assertThat(setup.get().direction()).isEqualTo(Direction.LONG);
    assertThat(setup.get().setupType()).isEqualTo(SetupType.TREND_PULLBACK);
  }

  @Test
  void noPullbackWhenTheCandleNeverCameNearTheAverage() {
    var setup =
        detector.detect(
            MarketRegime.TRENDING_UP,
            candle(97000, 97400, 96900, 97300),
            snap(97300, 96000, 95500, 62, 0.8, 1.0, 0, 0),
            snap(97000, 95950, 95450, 60, 0.8, 1.0, 98000, 0));

    assertThat(setup).isEmpty();
  }

  @Test
  void closeAboveTheLastSwingHighOnVolumeIsABreakout() {
    // Previous candle's nearest resistance 97,200; this close 97,300 on 1.5x volume.
    var setup =
        detector.detect(
            MarketRegime.TRENDING_UP,
            candle(97000, 97400, 97000, 97300),
            snap(97300, 96800, 95500, 64, 0.9, 1.5, 0, 0),
            snap(97000, 96750, 95450, 60, 0.8, 1.0, 97200, 0));

    assertThat(setup).isPresent();
    assertThat(setup.get().setupType()).isEqualTo(SetupType.BREAKOUT);
  }

  @Test
  void aBreakoutFarFromTheAverageIsChasing() {
    var setup =
        detector.detect(
            MarketRegime.TRENDING_UP,
            candle(97000, 97400, 96900, 97300),
            snap(97300, 96000, 95500, 64, 0.9, 1.5, 0, 0),
            snap(97000, 95950, 95450, 60, 0.8, 1.0, 97200, 0));

    assertThat(setup).isEmpty();
  }

  @Test
  void pullbackSellInADowntrendMirrorsTheBuy() {
    var setup =
        detector.detect(
            MarketRegime.TRENDING_DOWN,
            candle(95900, 95950, 95600, 95700),
            snap(95700, 96000, 96500, 45, 0.4, 1.0, 0, 0),
            null);

    assertThat(setup).isPresent();
    assertThat(setup.get().direction()).isEqualTo(Direction.SHORT);
  }

  @Test
  void rangeBottomWithStretchedRsiTurningUpIsARangeBuy() {
    var setup =
        detector.detect(
            MarketRegime.RANGING,
            candle(95900, 96100, 95800, 96000),
            snap(96000, 96300, 96300, 35, 0.1, 1.0, 0, 0),
            null);

    assertThat(setup).isPresent();
    assertThat(setup.get().setupType()).isEqualTo(SetupType.RANGE_REVERSAL);
    assertThat(setup.get().direction()).isEqualTo(Direction.LONG);
  }

  @Test
  void chaoticMarketsGiveNothing() {
    assertThat(
            detector.detect(
                MarketRegime.CHAOTIC,
                candle(96100, 96400, 96050, 96300),
                snap(96300, 96000, 95500, 55, 0.6, 1.0, 0, 0),
                null))
        .isEmpty();
  }

  private static Candle candle(double open, double high, double low, double close) {
    return new Candle(
        "BTCUSD",
        Timeframe.M5,
        Instant.parse("2026-12-10T05:00:00Z"),
        BigDecimal.valueOf(open),
        BigDecimal.valueOf(high),
        BigDecimal.valueOf(low),
        BigDecimal.valueOf(close),
        BigDecimal.TEN);
  }

  /** Snapshot with ATR 400 and the fields the detector reads. */
  private static IndicatorSnapshot snap(
      double close,
      double ema20,
      double ema50,
      double rsi,
      double percentB,
      double volumeRatio,
      double resistance,
      double support) {
    return new IndicatorSnapshot(
        close,
        ema20,
        ema50,
        90000,
        0.3,
        rsi,
        0,
        0,
        0,
        30,
        25,
        15,
        400,
        0.4,
        50,
        2,
        40,
        percentB,
        volumeRatio,
        close + 1000,
        close - 1000,
        1,
        0,
        close - 800,
        close + 800,
        resistance,
        support);
  }
}
