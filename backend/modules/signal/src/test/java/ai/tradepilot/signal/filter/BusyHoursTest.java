package ai.tradepilot.signal.filter;

import static org.assertj.core.api.Assertions.assertThat;

import ai.tradepilot.common.domain.TradingStyle;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** Tests the busy-hours filter on the default London and New York sessions (ADR-0033). */
class BusyHoursTest {

  private final BusyHours hours = new BusyHours(BusyHoursSettings.defaults());

  @Test
  void londonMorningIsBusy() {
    // Wednesday 2026-12-09 09:30 UTC = 09:30 London (winter time)
    assertThat(hours.quietReason(TradingStyle.SCALP, Instant.parse("2026-12-09T09:30:00Z")))
        .isEmpty();
  }

  @Test
  void newYorkAfternoonIsBusyAfterLondonCloses() {
    // 19:00 UTC = 14:00 New York, London already closed
    Instant at = Instant.parse("2026-12-09T19:00:00Z");
    assertThat(hours.quietReason(TradingStyle.SCALP, at)).isEmpty();
    assertThat(hours.openSessions(at))
        .extracting(BusyHoursSettings.Session::name)
        .containsExactly("New York");
  }

  @Test
  void asianNightIsQuietAndSaysWhenLondonOpens() {
    // 03:00 UTC = 08:30 India; London opens at 08:00 UTC in winter, in 5 hours
    assertThat(hours.quietReason(TradingStyle.SCALP, Instant.parse("2026-12-09T03:00:00Z")))
        .hasValue(
            "Market is quiet right now (outside London and New York hours). Scalps wait for busy"
                + " hours; London opens in 5 h");
  }

  @Test
  void weekendsAreQuietUntilMonday() {
    // Saturday 2026-12-12 12:00 UTC; London opens Monday 08:00 UTC, 44 hours later
    assertThat(hours.quietReason(TradingStyle.SCALP, Instant.parse("2026-12-12T12:00:00Z")))
        .hasValueSatisfying(r -> assertThat(r).endsWith("London opens in 44 h"));
  }

  @Test
  void daylightSavingMovesTheSession() {
    // 2026-07-01 07:30 UTC = 08:30 London summer time: open
    assertThat(hours.quietReason(TradingStyle.SCALP, Instant.parse("2026-07-01T07:30:00Z")))
        .isEmpty();
  }

  @Test
  void otherStylesAndASwitchedOffFilterNeverWait() {
    Instant night = Instant.parse("2026-12-09T03:00:00Z");
    assertThat(hours.quietReason(TradingStyle.SWING, night)).isEmpty();
    BusyHours off =
        new BusyHours(new BusyHoursSettings(false, Set.of(TradingStyle.SCALP), List.of()));
    assertThat(off.quietReason(TradingStyle.SCALP, night)).isEmpty();
  }

  @Test
  void durationsReadPlainly() {
    assertThat(BusyHours.plain(java.time.Duration.ofMinutes(45))).isEqualTo("45 min");
    assertThat(BusyHours.plain(java.time.Duration.ofMinutes(200))).isEqualTo("3 h 20 min");
  }
}
