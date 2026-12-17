package ai.tradepilot.signal.radar;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Timeframe;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Tests {@link ThreeMinuteBars}: UTC alignment, completeness, no lookahead (R15). */
class ThreeMinuteBarsTest {

  /** A 3m boundary: 2026-12-17T09:00:00Z is a multiple of 180 seconds. */
  private static final Instant T0 = Instant.parse("2026-12-17T09:00:00Z");

  /** A 1m candle opening {@code minute} minutes after T0. */
  private static Candle minute(int minute, double open, double high, double low, double close) {
    return new Candle(
        "XAUTUSD",
        Timeframe.M1,
        T0.plusSeconds(60L * minute),
        BigDecimal.valueOf(open),
        BigDecimal.valueOf(high),
        BigDecimal.valueOf(low),
        BigDecimal.valueOf(close),
        BigDecimal.ONE);
  }

  /** Flat 1m candles for minutes {@code [from, to)}. */
  private static List<Candle> minutes(int from, int to) {
    List<Candle> out = new ArrayList<>();
    for (int m = from; m < to; m++) {
      out.add(minute(m, 100 + m, 101 + m, 99 + m, 100.5 + m));
    }
    return out;
  }

  @Test
  void mergesThreeMinutesAlignedToUtc() {
    List<Candle> in =
        List.of(minute(0, 10, 12, 9, 11), minute(1, 11, 15, 10, 14), minute(2, 14, 14, 8, 9));

    ThreeMinuteBars.Result r = ThreeMinuteBars.build(in, T0, T0.plusSeconds(180));

    assertThat(r.bars()).hasSize(1);
    Candle bar = r.bars().get(0);
    assertThat(bar.timeframe()).isEqualTo(Timeframe.M3);
    assertThat(bar.openTime()).isEqualTo(T0);
    assertThat(bar.open()).isEqualByComparingTo("10");
    assertThat(bar.high()).isEqualByComparingTo("15");
    assertThat(bar.low()).isEqualByComparingTo("8");
    assertThat(bar.close()).isEqualByComparingTo("9");
    assertThat(bar.volume()).isEqualByComparingTo("3");
    assertThat(r.gaps()).isEmpty();
  }

  @Test
  void bucketsStartAtMultiplesOf180SecondsEvenWhenTheWindowDoesNot() {
    // Window starts at minute 1: the bucket at minute 0 is outside, the next starts at minute 3.
    ThreeMinuteBars.Result r =
        ThreeMinuteBars.build(minutes(0, 9), T0.plusSeconds(60), T0.plusSeconds(540));

    assertThat(r.bars())
        .extracting(Candle::openTime)
        .containsExactly(T0.plusSeconds(180), T0.plusSeconds(360));
    r.bars().forEach(b -> assertThat(b.openTime().getEpochSecond() % 180).isZero());
  }

  @Test
  void neverBuildsABarThatHasNotClosed() {
    // At 09:07:30 minutes 0..6 have closed and minute 7 is forming: buckets 0 and 3 are done,
    // bucket 6 (minutes 6, 7, 8) is not.
    Instant now = T0.plusSeconds(450);
    ThreeMinuteBars.Result r = ThreeMinuteBars.build(minutes(0, 8), T0, now);

    assertThat(r.bars()).extracting(Candle::openTime).containsExactly(T0, T0.plusSeconds(180));
    assertThat(r.formingDropped()).isEqualTo(1);
    assertThat(r.bars()).allSatisfy(b -> assertThat(b.closeTime()).isBeforeOrEqualTo(now));
    assertThat(r.gaps()).isEmpty();
  }

  @Test
  void futureMinutesAreNeverRead() {
    // A feed that (wrongly) hands back candles after now must not change the bars.
    Instant now = T0.plusSeconds(180);
    ThreeMinuteBars.Result clean = ThreeMinuteBars.build(minutes(0, 3), T0, now);
    ThreeMinuteBars.Result withFuture = ThreeMinuteBars.build(minutes(0, 12), T0, now);

    assertThat(withFuture.bars()).isEqualTo(clean.bars());
  }

  @Test
  void missingMinuteSkipsTheBucketAndSaysWhich() {
    List<Candle> in = new ArrayList<>(minutes(0, 6));
    in.remove(4); // minute 4 missing

    ThreeMinuteBars.Result r = ThreeMinuteBars.build(in, T0, T0.plusSeconds(360));

    assertThat(r.bars()).extracting(Candle::openTime).containsExactly(T0);
    assertThat(r.gaps()).hasSize(1);
    assertThat(r.gaps().get(0).openTime()).isEqualTo(T0.plusSeconds(180));
    assertThat(r.gaps().get(0).missing()).containsExactly(T0.plusSeconds(240));
  }

  @Test
  void duplicatesKeepTheLastAndOrderDoesNotMatter() {
    List<Candle> in = new ArrayList<>(minutes(0, 3));
    in.add(minute(1, 101, 200, 100, 101.5)); // a corrected copy of minute 1
    List<Candle> reversed = new ArrayList<>(minutes(0, 3));
    java.util.Collections.reverse(reversed);

    ThreeMinuteBars.Result withCopy = ThreeMinuteBars.build(in, T0, T0.plusSeconds(180));
    ThreeMinuteBars.Result backwards = ThreeMinuteBars.build(reversed, T0, T0.plusSeconds(180));

    assertThat(withCopy.bars().get(0).high()).isEqualByComparingTo("200");
    assertThat(backwards.bars().get(0).open()).isEqualByComparingTo("100");
    assertThat(backwards.bars().get(0).close()).isEqualByComparingTo("102.5");
  }

  @Test
  void refusesOtherCandleSizes() {
    Candle five =
        new Candle(
            "BTCUSD",
            Timeframe.M5,
            T0,
            BigDecimal.ONE,
            BigDecimal.ONE,
            BigDecimal.ONE,
            BigDecimal.ONE,
            BigDecimal.ONE);
    assertThatThrownBy(() -> ThreeMinuteBars.build(List.of(five), T0, T0.plusSeconds(600)))
        .isInstanceOf(IllegalArgumentException.class);
  }
}
