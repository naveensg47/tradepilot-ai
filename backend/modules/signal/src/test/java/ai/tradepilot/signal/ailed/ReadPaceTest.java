package ai.tradepilot.signal.ailed;

import static org.assertj.core.api.Assertions.assertThat;

import ai.tradepilot.signal.ailed.ReadPace.Pace;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** The AI's reads are spread over the whole budget day (ADR-0128). */
class ReadPaceTest {

  private static final List<String> BOTH = List.of("XAUTUSD", "BTCUSD");
  private static final BigDecimal COST = new BigDecimal("0.05");
  private static final Instant MIDNIGHT = Instant.parse("2026-12-10T00:00:00Z");

  private final ReadPace pace = new ReadPace(live());

  @Test
  void aFullDayAtTheConfiguredPaceIs133Reads() {
    // Gold: 17.5 quiet hours x 4 + 6.5 open hours x 6 = 109. Bitcoin: 24.
    assertThat(pace.costOfRest(BOTH, MIDNIGHT, Pace.FULL, BigDecimal.ONE))
        .isEqualByComparingTo("133");
  }

  @Test
  void slowsQuietHoursBeforeTheOpens() {
    assertThat(pace.affordable(BOTH, MIDNIGHT, new BigDecimal("9"), COST)).isEqualTo(Pace.FULL);
    assertThat(pace.affordable(BOTH, MIDNIGHT, new BigDecimal("5"), COST))
        .isEqualTo(Pace.QUIET_HALF);
    assertThat(pace.affordable(BOTH, MIDNIGHT, new BigDecimal("0.5"), COST))
        .isEqualTo(Pace.SLOWEST);
  }

  @Test
  void theOldFiveDollarsNowReachTheEndOfTheDay() {
    // Reads only, at the real cost per read, with $4.50 to spend.
    assertThat(lastReadHour(new BigDecimal("4.50"))).isEqualTo(23);
  }

  @Test
  void anExpensiveMorningStillLeavesReadsInTheLastHour() {
    // $6 of $9 gone by 07:00 UTC (extra reads, stronger model).
    BigDecimal left = new BigDecimal("3");
    int lastHour = 0;
    for (Instant t = MIDNIGHT.plus(Duration.ofHours(7));
        t.isBefore(MIDNIGHT.plus(Duration.ofDays(1)));
        t = t.plus(Duration.ofMinutes(5))) {
      for (String symbol : BOTH) {
        if (left.signum() > 0 && pace.due(symbol, t, pace.affordable(BOTH, t, left, COST))) {
          left = left.subtract(COST);
          lastHour = t.isBefore(Instant.parse("2026-12-10T23:00:00Z")) ? 0 : lastHour + 1;
        }
      }
    }
    assertThat(lastHour).isPositive();
  }

  @Test
  void whereStrategiesLeadTheDayNeedsAboutAQuarterOfTheReads() {
    ReadPace led = new ReadPace(live(), java.util.Set.copyOf(BOTH), 4);
    BigDecimal one = BigDecimal.ONE;

    assertThat(pace.costOfRest(BOTH, MIDNIGHT, ReadPace.Pace.FULL, one).intValue()).isEqualTo(133);
    assertThat(led.costOfRest(BOTH, MIDNIGHT, ReadPace.Pace.FULL, one).intValue())
        .isBetween(28, 38);
  }

  /** The UTC hour of the day's last read when only scheduled reads spend money. */
  private int lastReadHour(BigDecimal dollars) {
    BigDecimal left = dollars;
    int hour = -1;
    for (int i = 0; i < 288; i++) {
      Instant t = MIDNIGHT.plus(Duration.ofMinutes(5L * i));
      for (String symbol : BOTH) {
        if (left.signum() > 0 && pace.due(symbol, t, pace.affordable(BOTH, t, left, COST))) {
          left = left.subtract(COST);
          hour = i / 12;
        }
      }
    }
    return hour;
  }

  /** The app's schedule: gold every 15 minutes and 10 in the opens, Bitcoin hourly. */
  private static AiLedSettings live() {
    AiLedSettings d = AiLedSettings.defaults();
    return new AiLedSettings(
        true,
        BOTH,
        Duration.ofMinutes(15),
        Duration.ofMinutes(10),
        d.fastWindows(),
        d.bigCandleAtr(),
        d.baseTimeframe(),
        d.contextTimeframes(),
        d.budgetShare(),
        d.minFirstTargetPoints(),
        d.costPoints(),
        d.tp1CostMultiple(),
        Map.of("BTCUSD", Duration.ofHours(1)));
  }
}
