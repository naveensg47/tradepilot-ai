package ai.tradepilot.app;

import static org.assertj.core.api.Assertions.assertThat;

import ai.tradepilot.context.calendar.EconomicEvent;
import ai.tradepilot.context.calendar.EventCalendar;
import ai.tradepilot.context.calendar.EventImpact;
import ai.tradepilot.context.calendar.FeedEvent;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Integration test: Flyway V15 and the calendar feed upsert. A feed correction updates the same
 * row, but never moves an event that is already close (its blackout may be running).
 */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest
@Import(PostgresTestContainer.class)
class JdbcEventCalendarFeedIT {

  private static final Instant NOW = Instant.parse("2030-01-07T12:00:00Z");

  @Autowired private EventCalendar calendar;

  @Test
  void upsertsByFeedIdAndLeavesNearEventsAlone() {
    Instant far = NOW.plus(Duration.ofDays(1));
    Instant near = NOW.plus(Duration.ofMinutes(30));
    calendar.syncFeed(
        List.of(
            new FeedEvent("it-far", "US CPI", far, EventImpact.HIGH),
            new FeedEvent("it-near", "US FOMC", near, EventImpact.HIGH)),
        NOW.plus(Duration.ofHours(2)),
        NOW);

    Instant later = NOW.plus(Duration.ofHours(3));
    int written =
        calendar.syncFeed(
            List.of(
                new FeedEvent("it-far", "US CPI y/y", far.plusSeconds(600), EventImpact.HIGH),
                new FeedEvent("it-near", "US FOMC moved", near.plusSeconds(7200), EventImpact.LOW)),
            NOW.plus(Duration.ofHours(2)),
            later);

    assertThat(written).isEqualTo(1);
    List<EconomicEvent> stored = calendar.between(NOW, NOW.plus(Duration.ofDays(2)));
    assertThat(stored)
        .filteredOn(e -> e.source().equals("FEED"))
        .extracting(EconomicEvent::title)
        .containsExactly("US FOMC", "US CPI y/y");
    assertThat(calendar.lastFeedSync()).contains(later);
  }
}
