package ai.tradepilot.signal.targetcheck;

import static org.assertj.core.api.Assertions.assertThat;

import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.common.domain.Timeframe;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Unit tests for replaying one setup over 15 minute candles. */
class CandleReplayTest {

  private static final Instant T0 = Instant.parse("2026-12-01T10:00:00Z");
  private static final Instant END = T0.plus(Duration.ofHours(24));
  private static final BigDecimal ENTRY = new BigDecimal("96000");
  private static final BigDecimal STOP = new BigDecimal("95600");
  private static final BigDecimal T1 = new BigDecimal("96400");
  private static final BigDecimal POINTS = new BigDecimal("200");

  @Test
  void targetBeforeStopCountsAsReachedWithTheTimeItTook() {
    List<Candle> candles = List.of(c(0, 96050, 95900), c(1, 96210, 96000), c(2, 96000, 95500));

    ReplayResult r = longReplay(candles, null);

    assertThat(r.outcome()).isEqualTo(TargetOutcome.TARGET);
    assertThat(r.resultPoints()).isEqualByComparingTo("200");
    assertThat(r.timeToTarget()).isEqualTo(Duration.ofMinutes(30));
    assertThat(r.t1First()).isFalse();
    assertThat(r.stopPoints()).isEqualByComparingTo("400");
  }

  @Test
  void aCandleTouchingBothStopAndTargetCountsAsTheStop() {
    ReplayResult r = longReplay(List.of(c(0, 96300, 95500)), null);

    assertThat(r.outcome()).isEqualTo(TargetOutcome.STOP);
    assertThat(r.resultPoints()).isEqualByComparingTo("-400");
  }

  @Test
  void neitherWithinTheHoldingTimeEndsAtTheLastClose() {
    ReplayResult r = longReplay(List.of(c(0, 96100, 95900), c(1, 96150, 95950)), null);

    assertThat(r.outcome()).isEqualTo(TargetOutcome.TIMED_OUT);
    assertThat(r.resultPoints()).isEqualByComparingTo("50");
  }

  @Test
  void aShortSetupWinsWhenPriceFalls() {
    ReplayResult r =
        CandleReplay.replay(
            Direction.SHORT,
            ENTRY,
            new BigDecimal("96400"),
            new BigDecimal("95600"),
            POINTS,
            T0,
            null,
            END,
            List.of(c(0, 96100, 95700), c(1, 95800, 95500)));

    assertThat(r.outcome()).isEqualTo(TargetOutcome.TARGET);
    assertThat(r.t1First()).isTrue();
  }

  @Test
  void aLimitEntryThatIsNeverTouchedIsNotFilled() {
    ReplayResult r =
        longReplay(
            List.of(c(0, 96500, 96100), c(1, 96600, 96300)), T0.plus(Duration.ofMinutes(15)));

    assertThat(r.outcome()).isEqualTo(TargetOutcome.NOT_FILLED);
  }

  private static ReplayResult longReplay(List<Candle> candles, Instant entryDeadline) {
    return CandleReplay.replay(
        Direction.LONG, ENTRY, STOP, T1, POINTS, T0, entryDeadline, END, candles);
  }

  /** A 15 minute candle {@code index} quarters after T0; close is the midpoint. */
  private static Candle c(int index, double high, double low) {
    BigDecimal h = BigDecimal.valueOf(high);
    BigDecimal l = BigDecimal.valueOf(low);
    BigDecimal mid = h.add(l).divide(BigDecimal.TWO);
    return new Candle(
        "BTCUSD",
        Timeframe.M15,
        T0.plus(Duration.ofMinutes(15L * index)),
        mid,
        h,
        l,
        mid,
        BigDecimal.ONE);
  }
}
