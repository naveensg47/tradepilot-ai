package ai.tradepilot.signal.filter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.marketdata.CandleRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Tests reading the 1 hour and 4 hour trends and combining them (ADR-0033). */
class BigPictureReaderTest {

  private static final Instant START = Instant.parse("2026-01-01T00:00:00Z");

  @Test
  void aSteadyRiseIsUp() {
    FrameTrend t = BigPictureReader.trendOf(Timeframe.H1, line(Timeframe.H1, 300, 1), 20, 50);

    assertThat(t.trend()).isEqualTo(Trend.UP);
    assertThat(t.fastEma()).isGreaterThan(t.slowEma());
  }

  @Test
  void aSteadyFallIsDown() {
    assertThat(BigPictureReader.trendOf(Timeframe.H4, line(Timeframe.H4, 300, -1), 20, 50).trend())
        .isEqualTo(Trend.DOWN);
  }

  @Test
  void aRiseThatJustBrokeDownIsMixed() {
    List<Candle> candles = line(Timeframe.H1, 300, 1);
    // a sharp drop under the slow average while the fast one is still above it
    candles.add(candle(Timeframe.H1, 300, 1260));

    assertThat(BigPictureReader.trendOf(Timeframe.H1, candles, 20, 50).trend())
        .isEqualTo(Trend.MIXED);
  }

  @Test
  void tooFewCandlesCountAsMixed() {
    FrameTrend t = BigPictureReader.trendOf(Timeframe.H4, line(Timeframe.H4, 60, 1), 20, 50);

    assertThat(t.trend()).isEqualTo(Trend.MIXED);
    assertThat(t.candles()).isEqualTo(60);
  }

  @Test
  void readsOnlyCandlesClosedBeforeTheCurrentOneOfEachSize() {
    CandleRepository repo = mock(CandleRepository.class);
    when(repo.findLatest(
            eq("BTCUSD"), eq(Timeframe.H1), eq(Instant.parse("2026-12-09T10:00:00Z")), eq(250)))
        .thenReturn(line(Timeframe.H1, 250, 1));
    when(repo.findLatest(
            eq("BTCUSD"), eq(Timeframe.H4), eq(Instant.parse("2026-12-09T08:00:00Z")), eq(250)))
        .thenReturn(line(Timeframe.H4, 250, 1));
    BigPictureReader reader = new BigPictureReader(repo, BigPictureSettings.defaults());

    BigPicture picture = reader.read("BTCUSD", Instant.parse("2026-12-09T10:05:00Z"));

    assertThat(picture.overall()).isEqualTo(Trend.UP);
    assertThat(picture.plain()).isEqualTo("1h up, 4h up");
    verify(repo).findLatest("BTCUSD", Timeframe.H4, Instant.parse("2026-12-09T08:00:00Z"), 250);
  }

  @Test
  void onlyAnAgreeingBigPictureLetsATradeThrough() {
    BigPicture up = BigPicture.of(List.of(frame(Trend.UP), frame(Trend.UP)));
    BigPicture mixed = BigPicture.of(List.of(frame(Trend.UP), frame(Trend.MIXED)));

    assertThat(up.agrees(Direction.LONG)).isTrue();
    assertThat(up.agrees(Direction.SHORT)).isFalse();
    assertThat(mixed.overall()).isEqualTo(Trend.MIXED);
    assertThat(mixed.agrees(Direction.LONG)).isFalse();
    assertThat(mixed.agrees(Direction.SHORT)).isFalse();
  }

  private static FrameTrend frame(Trend trend) {
    return new FrameTrend("1h", trend, 1, 1, 1, 250);
  }

  /** Candles on a straight line from 1000, rising or falling one point each. */
  private static List<Candle> line(Timeframe size, int count, int step) {
    List<Candle> list = new ArrayList<>();
    for (int i = 0; i < count; i++) {
      list.add(candle(size, i, 1000 + (double) step * i));
    }
    return list;
  }

  private static Candle candle(Timeframe size, int index, double close) {
    BigDecimal c = BigDecimal.valueOf(close);
    return new Candle(
        "BTCUSD",
        size,
        START.plus(size.duration().multipliedBy(index)),
        c,
        c.add(BigDecimal.ONE),
        c.subtract(BigDecimal.ONE),
        c,
        BigDecimal.TEN);
  }
}
