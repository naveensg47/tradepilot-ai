package ai.tradepilot.notification.chart;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Timeframe;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;

/** Draws trade pictures (ADR-0065) without Spring or a network. */
class TradeChartRendererTest {

  static final Instant START = Instant.parse("2026-12-14T06:00:00Z");

  @Test
  void drawsAPngOfTheAskedSize() throws IOException {
    byte[] png = new TradeChartRenderer().render(chart(null), 1200, 675);

    BufferedImage image = ImageIO.read(new ByteArrayInputStream(png));
    assertThat(image.getWidth()).isEqualTo(1200);
    assertThat(image.getHeight()).isEqualTo(675);
  }

  @Test
  void aClosedTradeIsDrawnWithItsExit() throws IOException {
    byte[] png = new TradeChartRenderer().render(chart(new BigDecimal("2662.5")), 900, 500);

    assertThat(ImageIO.read(new ByteArrayInputStream(png))).isNotNull();
  }

  @Test
  void aChartNeedsCandles() {
    TradeChart empty =
        new TradeChart(
            "t",
            "s",
            "",
            true,
            List.of(),
            BigDecimal.ONE,
            BigDecimal.TEN,
            List.of(),
            null,
            null,
            null);

    assertThatThrownBy(() -> new TradeChartRenderer().render(empty, 900, 500))
        .isInstanceOf(IllegalArgumentException.class);
  }

  /** A gold buy at 2650 with stop 2642 and targets 2658/2666/2675 on 60 five-minute candles. */
  static TradeChart chart(BigDecimal exit) {
    return new TradeChart(
        "Gold Buy · Trade opened",
        "5m candles · Mon 14 Dec, 11:30 IST",
        "Why: Buyers defended 2648 twice; a break of the morning high should run to 2666.",
        true,
        candles(60),
        new BigDecimal("2650"),
        new BigDecimal("2642"),
        List.of(new BigDecimal("2658"), new BigDecimal("2666"), new BigDecimal("2675")),
        exit,
        START.plusSeconds(48 * 300),
        exit == null ? null : START.plusSeconds(56 * 300));
  }

  /** A gentle up-and-down series around 2650. */
  static List<Candle> candles(int n) {
    List<Candle> out = new ArrayList<>();
    double price = 2645;
    for (int i = 0; i < n; i++) {
      double open = price;
      double close = price + Math.sin(i / 4.0) * 2;
      out.add(
          new Candle(
              "XAUTUSD",
              Timeframe.M5,
              START.plusSeconds(i * 300L),
              BigDecimal.valueOf(open),
              BigDecimal.valueOf(Math.max(open, close) + 1),
              BigDecimal.valueOf(Math.min(open, close) - 1),
              BigDecimal.valueOf(close),
              BigDecimal.TEN));
      price = close;
    }
    return out;
  }
}
