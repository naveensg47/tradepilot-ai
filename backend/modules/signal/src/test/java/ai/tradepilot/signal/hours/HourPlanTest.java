package ai.tradepilot.signal.hours;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.common.domain.Timeframe;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Unit tests of {@link HourPlan} and the hours of {@link HourRule}. */
class HourPlanTest {

  private static final Instant START = Instant.parse("2027-01-04T22:55:00Z");
  private static final HourRule GOLD = HourRule.GOLD_NIGHT_RETURN;

  @Test
  void goldGoesAgainstAMoveOfMoreThanATwentiethOfAPercent() {
    assertThat(HourPlan.of(GOLD, 4000, 4004, 0).direction()).isEqualTo(Direction.SHORT);
    assertThat(HourPlan.of(GOLD, 4000, 3996, 0).direction()).isEqualTo(Direction.LONG);
    assertThat(HourPlan.of(GOLD, 4000, 4001.9, 0).direction()).isNull();
  }

  @Test
  void bitcoinMeasuresTheMoveAndTheStopByTheUsualDay() {
    // 3% a day: a big move in 4 hours is 0.8 * 3 * sqrt(1/6) = 0.98%.
    HourPlan turn = HourPlan.of(HourRule.BITCOIN_OPEN_TURN, 100, 101, 3);
    assertThat(turn.direction()).isEqualTo(Direction.SHORT);
    assertThat(turn.stopPct()).isEqualTo(1.5);
    assertThat(HourPlan.of(HourRule.BITCOIN_OPEN_TURN, 100, 100.9, 3).direction()).isNull();
    // In 2 hours 0.69% is big, and the late morning goes with it.
    assertThat(HourPlan.of(HourRule.BITCOIN_LATE_MORNING, 100, 100.7, 3).direction())
        .isEqualTo(Direction.LONG);
  }

  @Test
  void aTradeEndsAtItsHourItsStopOrItsTarget() {
    HourPlan sell = HourPlan.of(GOLD, 4000, 4008, 0);
    double cost = 0.034;
    assertThat(sell.result(GOLD, held("4008 4009 4000 4001", "4001 4003 3999 4000")))
        .isCloseTo(8 / 4008.0 * 100 - cost, within(1e-9));
    assertThat(sell.result(GOLD, held("4008 4021 4008 4020", "4020 4020 3900 3900")))
        .isCloseTo(-0.3 - 0.01 - cost, within(1e-9));
    assertThat(sell.result(GOLD, held("4008 4010 3980 3990"))).isCloseTo(0.6 - cost, within(1e-9));
    // A candle that opens beyond the stop fills there, not at the stop.
    assertThat(sell.result(GOLD, held("4008 4009 4007 4008", "4030 4035 4025 4030")))
        .isCloseTo(-(4030 / 4008.0 - 1) * 100 - 0.01 - cost, within(1e-9));
  }

  @Test
  void theUsualRangeNeedsEveryDay() {
    List<Candle> hours = new ArrayList<>();
    for (int day = 0; day < HourPlan.RANGE_DAYS; day++) {
      hours.add(candle(Timeframe.H1, START.plus(Duration.ofDays(day)), "100 103 101 102"));
      hours.add(
          candle(Timeframe.H1, START.plus(Duration.ofHours(24L * day + 1)), "102 102 99 100"));
    }
    assertThat(HourPlan.usualRange(hours, START).orElseThrow()).isCloseTo(4, within(1e-9));
    assertThat(HourPlan.usualRange(hours.subList(0, 20), START)).isEmpty();
  }

  @Test
  void theHoursFollowNewYorkThroughSummerAndWinter() {
    // 04:25 in India in winter, 03:25 in summer.
    assertThat(GOLD.startOn(LocalDate.of(2027, 1, 4)).toInstant()).isEqualTo(START);
    assertThat(GOLD.startOn(LocalDate.of(2027, 7, 5)).toInstant())
        .isEqualTo(Instant.parse("2027-07-05T21:55:00Z"));
    assertThat(GOLD.tradesOn(LocalDate.of(2027, 1, 7))).isTrue();
    assertThat(GOLD.tradesOn(LocalDate.of(2027, 1, 8))).isFalse();
  }

  /** 5 minute candles from the gold rule's hour; each is "open high low close". */
  private static List<Candle> held(String... prices) {
    List<Candle> out = new ArrayList<>();
    for (String p : prices) {
      out.add(candle(Timeframe.M5, START.plus(Duration.ofMinutes(5L * out.size())), p));
    }
    return out;
  }

  /** A candle from "open high low close". */
  static Candle candle(Timeframe frame, Instant open, String prices) {
    String[] p = prices.split(" ");
    return new Candle(
        "TEST",
        frame,
        open,
        new BigDecimal(p[0]),
        new BigDecimal(p[1]),
        new BigDecimal(p[2]),
        new BigDecimal(p[3]),
        BigDecimal.ONE);
  }
}
