package ai.tradepilot.signal.ailed;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import ai.tradepilot.analysis.priceaction.MarketStructure;
import ai.tradepilot.analysis.priceaction.PriceActionReader;
import ai.tradepilot.analysis.priceaction.Structure;
import ai.tradepilot.analysis.priceaction.StructureBreak;
import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.marketdata.CandleRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

/** A scalp is read on the 5m, 15m and hourly charts together (ADR-0116). */
class FrameAgreementTest {

  private static final Instant NOW = Instant.parse("2026-12-21T14:30:00Z");

  private final CandleRepository candles = mock(CandleRepository.class);
  private final PriceActionReader reader = mock(PriceActionReader.class);
  private final FrameAgreement agreement = new FrameAgreement(candles, reader);

  @Test
  void refusesABuyScalpWhenThe15mAndHourlyChartsBothFall() {
    charts(Structure.UP, Structure.DOWN, Structure.DOWN);

    assertThat(agreement.scalpAgainst("XAUTUSD", NOW, Direction.LONG))
        .hasValueSatisfying(why -> assertThat(why).contains("15m falling", "1h falling"));
    assertThat(agreement.scalpAgainst("XAUTUSD", NOW, Direction.SHORT)).isEmpty();
  }

  @Test
  void allowsAScalpWhenOneBiggerChartLeavesRoom() {
    charts(Structure.DOWN, Structure.SIDEWAYS, Structure.UP);

    assertThat(agreement.scalpAgainst("XAUTUSD", NOW, Direction.SHORT)).isEmpty();
    assertThat(agreement.scalpAgainst("XAUTUSD", NOW, Direction.LONG)).isEmpty();
  }

  @Test
  void missingCandlesNeverBlockATrade() {
    when(candles.findLatest(any(), any(), any(), anyInt())).thenThrow(new IllegalStateException());

    assertThat(agreement.scalpAgainst("XAUTUSD", NOW, Direction.LONG)).isEmpty();
  }

  @Test
  void describesTheThreeChartsTopDown() {
    charts(Structure.UP, Structure.SIDEWAYS, Structure.DOWN);

    assertThat(agreement.describe("XAUTUSD", NOW))
        .isEqualTo(
            "Scalp charts together (read 1h, then 15m, then 5m): 5m rising, 15m sideways,"
                + " 1h falling.\n");
  }

  /** Gives the 5m, 15m and hourly charts these structures. */
  private void charts(Structure m5, Structure m15, Structure h1) {
    chart(Timeframe.M5, m5);
    chart(Timeframe.M15, m15);
    chart(Timeframe.H1, h1);
  }

  /** One chart with one candle and the given structure. */
  private void chart(Timeframe tf, Structure trend) {
    List<Candle> list =
        List.of(
            new Candle(
                "XAUTUSD",
                tf,
                tf.floor(NOW).minus(tf.duration()),
                BigDecimal.TEN,
                BigDecimal.TEN,
                BigDecimal.TEN,
                BigDecimal.TEN,
                BigDecimal.ONE));
    when(candles.findLatest(eq("XAUTUSD"), eq(tf), any(), anyInt())).thenReturn(list);
    when(reader.structureOf(list))
        .thenReturn(new MarketStructure(trend, StructureBreak.NONE, 0, 0));
  }
}
