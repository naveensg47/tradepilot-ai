package ai.tradepilot.indexes;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

/** Tests when the Indian exchanges trade, in UTC instants. */
class TradingDaysTest {

  private final TradingDays days = new TradingDays(Fixtures.settings().holidays());

  @Test
  void skipsTheWeekendAndHolidays() {
    assertThat(days.nextOpen(Fixtures.FRIDAY)).isEqualTo("2027-01-04T03:45:00Z");
    assertThat(days.nextOpen(LocalDate.of(2027, 1, 25))).isEqualTo("2027-01-27T03:45:00Z");
  }

  @Test
  void aDayIsOverAQuarterOfAnHourAfterTheClose() {
    assertThat(days.lastOver(Instant.parse("2027-01-04T10:14:59Z"))).isEqualTo(Fixtures.FRIDAY);
    assertThat(days.lastOver(Instant.parse("2027-01-04T10:15:00Z"))).isEqualTo("2027-01-04");
    assertThat(days.lastOver(Instant.parse("2027-01-26T12:00:00Z"))).isEqualTo("2027-01-25");
  }
}
