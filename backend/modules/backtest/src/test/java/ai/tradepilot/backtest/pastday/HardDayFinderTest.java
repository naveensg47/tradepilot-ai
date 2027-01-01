package ai.tradepilot.backtest.pastday;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.HardDay;
import ai.tradepilot.common.domain.Timeframe;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Days are cut at midnight in India and measured against the day before (ADR-0204). */
class HardDayFinderTest {

  private static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");
  private static final LocalDate TODAY = LocalDate.of(2026, 12, 31);
  private static final LocalDate CRASH = LocalDate.of(2026, 12, 4);

  @Test
  void findsTheCrashOnItsIndianDayAndLeavesOutTodayAndTheFirstMonth() {
    List<Candle> hours = new ArrayList<>();
    Instant from = TODAY.minusDays(60).atStartOfDay(INDIA).toInstant();
    Instant to = TODAY.atTime(12, 0).atZone(INDIA).toInstant();
    for (Instant at = Timeframe.H1.floor(from); at.isBefore(to); at = at.plusSeconds(3600)) {
      // One hour late in the Indian evening falls to 80 and comes back to 90.
      boolean crash = at.equals(CRASH.atTime(22, 30).atZone(INDIA).toInstant());
      boolean after = at.isAfter(CRASH.atTime(22, 30).atZone(INDIA).toInstant());
      hours.add(
          hour(at, after ? 91 : 101, crash ? 80 : after ? 89 : 99, crash || after ? 90 : 100));
    }

    List<HardDay> days = HardDayFinder.measure(hours, TODAY, INDIA);

    HardDay worst = HardDay.hardest(days, 1).getFirst();
    assertThat(worst.day()).isEqualTo(CRASH);
    assertThat(worst.movePct()).isCloseTo(-10, within(0.01));
    assertThat(worst.rangePct()).isCloseTo(21, within(0.01));
    assertThat(days).extracting(HardDay::day).doesNotContain(TODAY).contains(TODAY.minusDays(1));
    assertThat(days.getFirst().day()).isAfterOrEqualTo(TODAY.minusDays(30));
    assertThat(HardDayFinder.measure(List.of(), TODAY, INDIA)).isEmpty();
  }

  private static Candle hour(Instant at, double high, double low, double close) {
    return new Candle(
        "BTCUSD",
        Timeframe.H1,
        at,
        BigDecimal.valueOf(close),
        BigDecimal.valueOf(high),
        BigDecimal.valueOf(low),
        BigDecimal.valueOf(close),
        BigDecimal.ONE);
  }
}
