package ai.tradepilot.journal.performance;

import static org.assertj.core.api.Assertions.assertThat;

import ai.tradepilot.journal.performance.PerformanceService.Period;
import java.time.Instant;
import org.junit.jupiter.api.Test;

/** The report periods are whole days in India, like the date filters of the lists (ADR-0164). */
class PerformancePeriodTest {

  /** Whatever the hour, 7 days start at midnight in India six days earlier. */
  @Test
  void aWeekStartsAtMidnightInIndia() {
    Instant start = Instant.parse("2026-12-20T18:30:00Z"); // 21 December, 00:00 in India

    assertThat(Period.WEEK.since(Instant.parse("2026-12-27T06:00:00Z"))).isEqualTo(start);
    assertThat(Period.WEEK.since(Instant.parse("2026-12-27T18:29:59Z"))).isEqualTo(start);
    // Half a minute later it is 28 December in India, though still the 27th in UTC.
    assertThat(Period.WEEK.since(Instant.parse("2026-12-27T18:30:00Z")))
        .isEqualTo(Instant.parse("2026-12-21T18:30:00Z"));
  }

  /** The longer periods count today as well, and all time has no start. */
  @Test
  void longerPeriodsAndAllTime() {
    Instant now = Instant.parse("2026-12-27T06:00:00Z");

    assertThat(Period.MONTH.since(now)).isEqualTo(Instant.parse("2026-11-27T18:30:00Z"));
    assertThat(Period.QUARTER.since(now)).isEqualTo(Instant.parse("2026-09-28T18:30:00Z"));
    assertThat(Period.ALL.since(now)).isNull();
  }
}
