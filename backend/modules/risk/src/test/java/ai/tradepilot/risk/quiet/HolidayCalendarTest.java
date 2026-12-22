package ai.tradepilot.risk.quiet;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** The market holidays, checked against CME's published 2026 and 2027 gold hours (ADR-0119). */
class HolidayCalendarTest {

  @ParameterizedTest
  @CsvSource({
    "2026-12-24, Christmas Eve, THIN, false",
    "2026-12-25, Christmas Day, SHUT, true",
    "2026-12-26, the day after Christmas, THIN, false",
    "2026-12-31, New Year's Eve, THIN, false",
    "2027-01-01, New Year's Day, SHUT, true",
    "2027-03-26, Good Friday, THIN, true",
    "2027-11-25, Thanksgiving, THIN, false",
    "2027-11-26, the day after Thanksgiving, THIN, false",
    // Christmas 2027 is a Saturday, so gold is shut on the Friday.
    "2027-12-24, Christmas (observed), SHUT, true"
  })
  void knowsTheHolidays(LocalDate day, String name, MarketHoliday.Kind kind, boolean goldClosed) {
    MarketHoliday holiday = HolidayCalendar.on(day).orElseThrow();

    assertThat(holiday.name()).isEqualTo(name);
    assertThat(holiday.kind()).isEqualTo(kind);
    assertThat(holiday.goldClosed()).isEqualTo(goldClosed);
  }

  @Test
  void knowsGoldsEarlyCloses() {
    assertThat(HolidayCalendar.on(LocalDate.parse("2026-12-24")).orElseThrow().goldCloseTime())
        .isEqualTo(LocalTime.of(13, 45));
    assertThat(HolidayCalendar.on(LocalDate.parse("2026-12-31")).orElseThrow().goldCloseTime())
        .isNull();
  }

  @Test
  void ordinaryDaysAreNotHolidays() {
    assertThat(HolidayCalendar.on(LocalDate.parse("2026-12-22"))).isEmpty();
    assertThat(HolidayCalendar.on(LocalDate.parse("2026-12-28"))).isEmpty();
  }

  @Test
  void aTradingDayStartsAt17InNewYorkTheEveningBefore() {
    // 24 Dec 16:59 and 17:00 New York time.
    assertThat(HolidayCalendar.tradingDay(Instant.parse("2026-12-24T21:59:00Z")))
        .isEqualTo("2026-12-24");
    assertThat(HolidayCalendar.tradingDay(Instant.parse("2026-12-24T22:00:00Z")))
        .isEqualTo("2026-12-25");
  }
}
