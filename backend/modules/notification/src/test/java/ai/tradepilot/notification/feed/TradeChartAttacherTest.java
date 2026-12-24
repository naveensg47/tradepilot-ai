package ai.tradepilot.notification.feed;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.marketdata.CandleRepository;
import ai.tradepilot.notification.Alert;
import ai.tradepilot.notification.AlertType;
import ai.tradepilot.notification.TestSettings;
import ai.tradepilot.notification.chart.ChartSettings;
import ai.tradepilot.notification.chart.TradeChart;
import ai.tradepilot.notification.chart.TradeChartRenderer;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Adding chart pictures to trade alerts (ADR-0065), and never losing an alert over one. */
class TradeChartAttacherTest {

  private static final Instant OPENED = Instant.parse("2026-12-14T10:00:00Z");
  private static final Alert TEXT = new Alert(AlertType.TRADE_OPENED, "opened");

  private final CandleRepository candles = mock(CandleRepository.class);
  private final List<TradeChart> drawn = new ArrayList<>();
  private final TradeChartRenderer renderer =
      new TradeChartRenderer() {
        @Override
        public byte[] render(TradeChart chart, int width, int height) {
          drawn.add(chart);
          return new byte[] {1, 2};
        }
      };
  private final TradeChartAttacher attacher =
      new TradeChartAttacher(candles, renderer, ChartSettings.defaults(), TestSettings.settings());

  @Test
  void anOpenedTradeGetsFiveMinuteCandlesWithEntryStopAndTargets() {
    when(candles.findRange(eq("XAUTUSD"), eq(Timeframe.M5), any(), any()))
        .thenReturn(candles(Timeframe.M5, 50));

    Alert out = attacher.attach(step("FILLED", null), TEXT);

    assertThat(out.hasChart()).isTrue();
    TradeChart chart = drawn.getFirst();
    assertThat(chart.title()).isEqualTo("Gold Buy · Trade opened");
    assertThat(chart.targets()).extracting(BigDecimal::intValue).containsExactly(2658, 2666, 2675);
    assertThat(chart.exit()).isNull();
    assertThat(chart.footer()).startsWith("Why: Buyers held 2648");
  }

  @Test
  void aLongTradeUsesBiggerCandlesSoItFits() {
    when(candles.findRange(eq("XAUTUSD"), eq(Timeframe.M15), any(), any()))
        .thenReturn(candles(Timeframe.M15, 80));

    // Held 20 hours: 240 five-minute candles do not fit in 160, 80 fifteen-minute ones do.
    Alert out =
        attacher.attach(
            step("CLOSED", OPENED.plusSeconds(20 * 3600)),
            new Alert(AlertType.TRADE_CLOSED, "closed"));

    assertThat(out.hasChart()).isTrue();
    assertThat(drawn.getFirst().exit()).isEqualByComparingTo("2662");
    assertThat(drawn.getFirst().subtitle()).startsWith("15m candles").contains("+$24.00");
  }

  @Test
  void noCandlesOrAFailureSendsTheTextAlone() {
    when(candles.findRange(any(), any(), any(), any())).thenReturn(List.of());
    assertThat(attacher.attach(step("FILLED", null), TEXT)).isSameAs(TEXT);

    when(candles.findRange(any(), any(), any(), any())).thenThrow(new IllegalStateException("db"));
    assertThat(attacher.attach(step("FILLED", null), TEXT)).isSameAs(TEXT);
  }

  @Test
  void otherStepsAreLeftAlone() {
    assertThat(attacher.attach(step("PARTIAL_EXIT", null), TEXT)).isSameAs(TEXT);
  }

  /** A gold buy at 2650, stop 2642, targets 2658/2666/2675, closed at 2662 when given. */
  private static TradeStep step(String type, Instant closedAt) {
    boolean closed = closedAt != null;
    return new TradeStep(
        9,
        type,
        "",
        closed ? closedAt : OPENED,
        5,
        "XAUTUSD",
        "LONG",
        new BigDecimal("2650"),
        new BigDecimal("2642"),
        new BigDecimal("2675"),
        2,
        new BigDecimal("16"),
        closed ? new BigDecimal("2662") : null,
        closed ? new BigDecimal("24") : null,
        closed ? "TAKE_PROFIT" : null,
        new TradeStep.TradePlan(
            new BigDecimal("2658"),
            new BigDecimal("2666"),
            new BigDecimal("2675"),
            "Buyers held 2648 twice.",
            OPENED,
            closedAt,
            null));
  }

  private static List<Candle> candles(Timeframe size, int n) {
    List<Candle> out = new ArrayList<>();
    for (int i = 0; i < n; i++) {
      BigDecimal p = BigDecimal.valueOf(2650 + i % 5);
      out.add(
          new Candle(
              "XAUTUSD",
              size,
              OPENED.minus(size.duration().multipliedBy(48 - i)),
              p,
              p.add(BigDecimal.ONE),
              p.subtract(BigDecimal.ONE),
              p,
              BigDecimal.ONE));
    }
    return out;
  }
}
