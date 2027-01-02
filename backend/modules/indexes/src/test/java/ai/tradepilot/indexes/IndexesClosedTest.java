package ai.tradepilot.indexes;

import static org.assertj.core.api.Assertions.assertThat;

import ai.tradepilot.context.closed.ClosedMarket;
import java.time.Instant;
import org.junit.jupiter.api.Test;

/** Tests when the Indian indexes count as shut. */
class IndexesClosedTest {

  private final IndexesClosed closed = new IndexesClosed(Fixtures.settings());

  @Test
  void aWeekendRunsFromFridaysCloseToMondaysOpen() {
    ClosedMarket nifty = closed.closedAt(Instant.parse("2027-01-02T20:00:00Z")).getFirst();

    assertThat(nifty.key()).isEqualTo("NIFTY50");
    assertThat(nifty.closedAt()).isEqualTo("2027-01-01T10:00:00Z");
    assertThat(nifty.opensAt()).isEqualTo("2027-01-04T03:45:00Z");
    assertThat(nifty.follows()).isNotNull();
  }

  @Test
  void aNightCountsFromTheMinuteOfTheClose() {
    assertThat(closed.closedAt(Instant.parse("2027-01-04T09:59:00Z"))).isEmpty();
    assertThat(closed.closedAt(Instant.parse("2027-01-04T10:00:00Z")).getFirst().opensAt())
        .isEqualTo("2027-01-05T03:45:00Z");
    assertThat(closed.closedAt(Instant.parse("2027-01-05T03:00:00Z")).getFirst().closedAt())
        .isEqualTo("2027-01-04T10:00:00Z");
  }

  @Test
  void aHolidayIsSteppedOver() {
    ClosedMarket nifty = closed.closedAt(Instant.parse("2027-01-26T06:00:00Z")).getFirst();

    assertThat(nifty.closedAt()).isEqualTo("2027-01-25T10:00:00Z");
    assertThat(nifty.opensAt()).isEqualTo("2027-01-27T03:45:00Z");
  }
}
