package ai.tradepilot.backtest.aitest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import ai.tradepilot.analysis.judge.SetupRequest;
import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Timeframe;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** A past read holds what the live read holds, and nothing from later (ADR-0137). */
class PastReaderTest {

  private static final int DAYS = 45;
  private static final Instant AT = PastFixtures.START.plus(Duration.ofDays(40)).plusSeconds(8100);

  private final List<Candle> walk = PastFixtures.walk(DAYS, 7);

  @Test
  void nothingThatHappensLaterChangesTheRead() {
    SetupRequest before = PastFixtures.market(walk, PastFixtures.NO_COSTS).read(AT).orElseThrow();
    // The same past, but the price crashes right after the moment.
    List<Candle> crash = new ArrayList<>();
    for (Candle c : walk) {
      crash.add(
          c.openTime().isBefore(AT)
              ? c
              : PastFixtures.candle(Timeframe.M5, c.openTime(), 2000, 2001, 1900, 1950));
    }

    SetupRequest after = PastFixtures.market(crash, PastFixtures.NO_COSTS).read(AT).orElseThrow();

    assertThat(after).isEqualTo(before);
  }

  @Test
  void holdsTheChartsAndLimitsOfALiveReadAndLeavesOutWhatWasNotRecorded() {
    SetupRequest read = PastFixtures.market(walk, PastFixtures.NO_COSTS).read(AT).orElseThrow();

    assertThat(read.aiLed()).isTrue();
    assertThat(read.candleOpenTime()).isEqualTo(AT.minusSeconds(300));
    assertThat(read.recentCandles().getLast().closeTime()).isEqualTo(AT);
    assertThat(read.priceAction())
        .contains("4h chart:", "1h chart:", "15m chart:", "Levels ahead:");
    assertThat(read.brief())
        .contains("trade types you may plan", "Scalp charts together")
        .doesNotContain("recent calls", "trade map");
    assertThat(read.derivatives()).isNull();
    assertThat(read.marketInputs()).isNull();
    assertThat(read.news().headlines()).isEmpty();
  }

  @Test
  void aMomentWithAGapOrTooLittleHistoryIsLeftOut() {
    List<Candle> gap = new ArrayList<>(walk);
    gap.removeIf(c -> c.closeTime().equals(AT));
    assertThat(PastFixtures.market(gap, PastFixtures.NO_COSTS).read(AT)).isEmpty();
    assertThat(
            PastFixtures.market(walk, PastFixtures.NO_COSTS)
                .read(PastFixtures.START.plusSeconds(3600)))
        .isEmpty();
  }

  @Test
  void anUnfinishedCandleIsNeverHandedOut() {
    PastCandles candles =
        new PastCandles(PastFixtures.GOLD, PastFixtures.frames(walk), AT.plusSeconds(1));

    // Asked for far too much, it still stops at what had closed.
    Instant farAhead = AT.plus(Duration.ofDays(3));
    assertThat(candles.findLatest(PastFixtures.GOLD, Timeframe.H1, farAhead, 5).getLast())
        .satisfies(c -> assertThat(c.closeTime()).isBeforeOrEqualTo(AT));
    assertThat(candles.findRange(PastFixtures.GOLD, Timeframe.M5, AT.minusSeconds(600), farAhead))
        .hasSize(2);
    assertThat(candles.findLatestOpenTime(PastFixtures.GOLD, Timeframe.M5))
        .contains(AT.minusSeconds(300));
    assertThatThrownBy(() -> candles.upsertAll(List.of()))
        .isInstanceOf(UnsupportedOperationException.class);
    assertThatThrownBy(() -> candles.findLatest("BTCUSD", Timeframe.M5, AT, 1))
        .isInstanceOf(IllegalArgumentException.class);
  }
}
