package ai.tradepilot.analysis.priceaction;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.common.domain.Timeframe;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Hand-drawn charts for each price action setup the reader knows. */
class PriceActionReaderTest {

  /** Midnight UTC two days before "today". */
  private static final Instant START = Instant.parse("2026-12-09T00:00:00Z");

  private final PriceActionReader reader = new PriceActionReader();

  /** Collects hourly candles from {@link #START}. */
  private static final class Chart {
    private final List<Candle> candles = new ArrayList<>();

    /** Adds one candle. */
    Chart add(double o, double h, double l, double c) {
      Instant t = START.plus(Duration.ofHours(candles.size()));
      candles.add(
          new Candle(
              "XAUTUSD",
              Timeframe.H1,
              t,
              BigDecimal.valueOf(o),
              BigDecimal.valueOf(h),
              BigDecimal.valueOf(l),
              BigDecimal.valueOf(c),
              BigDecimal.TEN));
      return this;
    }

    /** Adds quiet candles swinging around a middle price, equal highs and lows (no swings). */
    Chart flat(int count, double mid) {
      for (int i = 0; i < count; i++) {
        if (i % 2 == 0) {
          add(mid - 1, mid + 2, mid - 2, mid + 1);
        } else {
          add(mid + 1, mid + 2, mid - 2, mid - 1);
        }
      }
      return this;
    }
  }

  @Test
  void tooFewCandlesGiveAnEmptyRead() {
    PriceActionRead read = reader.read(new Chart().flat(10, 100).candles);

    assertThat(read.setup()).isEmpty();
    assertThat(read.atr()).isZero();
  }

  @Test
  void quietChartOffersNoSetup() {
    PriceActionRead read = reader.read(new Chart().flat(60, 100).candles);

    assertThat(read.setup()).isEmpty();
    assertThat(read.structure().trend()).isEqualTo(Structure.SIDEWAYS);
    assertThat(read.describe()).contains("yesterday's high 102").contains("structure: sideways");
  }

  @Test
  void stopRunUnderTheLowAndReclaimIsABuy() {
    Chart chart = new Chart().flat(52, 100);
    chart.add(99, 99.5, 96.8, 99.2); // ran under yesterday's and today's low (98) and closed back

    PriceActionRead read = reader.read(chart.candles);

    assertThat(read.lastCandle()).isEqualTo(CandleSignal.BULLISH_REJECTION);
    PriceActionSetup setup = read.setup().orElseThrow();
    assertThat(setup.direction()).isEqualTo(Direction.LONG);
    assertThat(setup.kind()).isEqualTo(PriceActionSetupKind.LIQUIDITY_SWEEP);
    assertThat(setup.reversal()).isTrue();
    assertThat(setup.stop()).isCloseTo(96.8 - 0.1 * read.atr(), within(1e-9));
    assertThat(setup.target()).isEqualTo(102);
    assertThat(setup.reason()).contains("Liquidity grab").contains("98");
  }

  @Test
  void stopRunOverTheHighAndRejectionIsASell() {
    Chart chart = new Chart().flat(52, 100);
    chart.add(101, 103.2, 100.5, 100.8);

    PriceActionSetup setup = reader.read(chart.candles).setup().orElseThrow();

    assertThat(setup.direction()).isEqualTo(Direction.SHORT);
    assertThat(setup.kind()).isEqualTo(PriceActionSetupKind.LIQUIDITY_SWEEP);
    assertThat(setup.target()).isEqualTo(98);
  }

  @Test
  void brokenHighThatHoldsOnTheRetestIsABuy() {
    Chart chart = new Chart().flat(50, 100);
    chart.add(101, 106, 100.5, 105.5); // breaks yesterday's and today's high (102)
    chart.add(105.5, 106, 104, 105).add(105, 106, 104, 105.2).add(105.2, 106, 104, 104.5);
    chart.add(104, 104.8, 102.2, 104.6); // back to 102, held

    PriceActionRead read = reader.read(chart.candles);

    PriceActionSetup setup = read.setup().orElseThrow();
    assertThat(setup.kind()).isEqualTo(PriceActionSetupKind.BREAK_RETEST);
    assertThat(setup.direction()).isEqualTo(Direction.LONG);
    assertThat(setup.stop()).isCloseTo(102 - 0.1 * read.atr(), within(1e-9));
    assertThat(setup.reason()).contains("held as support");
  }

  @Test
  void bigCandleThroughYesterdaysHighIsAMomentumBuy() {
    Chart chart = new Chart().flat(51, 100);
    chart.add(100, 105.2, 99.8, 105);

    PriceActionRead read = reader.read(chart.candles);

    assertThat(read.lastCandle()).isEqualTo(CandleSignal.BULLISH_MOMENTUM);
    PriceActionSetup setup = read.setup().orElseThrow();
    assertThat(setup.kind()).isEqualTo(PriceActionSetupKind.MOMENTUM_BREAK);
    assertThat(setup.stop()).isCloseTo(102.5 - 0.1 * read.atr(), within(1e-9));
    assertThat(setup.reason()).contains("above yesterday's high 102");
  }

  @Test
  void pullbackEndingWithEngulfingInARisingMarketIsAContinuationBuy() {
    Chart chart = new Chart();
    double p = 100;
    for (int leg = 0; leg < 10; leg++) {
      for (int k = 0; k < 4; k++) {
        chart.add(p, p + 2.4, p - 0.4, p + 2);
        p += 2;
      }
      for (int k = 0; k < 2; k++) {
        chart.add(p, p + 0.4, p - 1.9, p - 1.5);
        p -= 1.5;
      }
    }
    chart.add(p, p + 0.3, p - 1.6, p - 1.2);
    p -= 1.2;
    chart.add(p - 0.2, p + 1.8, p - 0.4, p + 1.6); // engulfs the last red candle

    PriceActionRead read = reader.read(chart.candles);

    assertThat(read.structure().trend()).isEqualTo(Structure.UP);
    assertThat(read.lastCandle()).isEqualTo(CandleSignal.BULLISH_ENGULFING);
    PriceActionSetup setup = read.setup().orElseThrow();
    assertThat(setup.kind()).isEqualTo(PriceActionSetupKind.TREND_CONTINUATION);
    assertThat(setup.direction()).isEqualTo(Direction.LONG);
    assertThat(setup.reversal()).isFalse();
  }

  @Test
  void roundNumbersFollowThePrice() {
    assertThat(PriceActionReader.roundStep(4200)).isEqualTo(20);
    assertThat(PriceActionReader.roundStep(95000)).isEqualTo(500);
    assertThat(PriceActionReader.roundStep(0)).isZero();
  }
}
