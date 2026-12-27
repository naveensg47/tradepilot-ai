package ai.tradepilot.context.alerts;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import ai.tradepilot.context.calendar.EventCalendar;
import ai.tradepilot.context.calendar.EventImpact;
import ai.tradepilot.context.calendar.FeedEvent;
import ai.tradepilot.context.calendar.feed.CalendarFeedSettings;
import ai.tradepilot.context.impact.NewsImpactService;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/** Unit tests of {@link WeekCalendarStore}: what is stored and what pauses trading. */
class WeekCalendarStoreTest {

  private static final Instant NOW = Instant.parse("2026-12-28T06:00:00Z");
  private static final Instant RELEASE = Instant.parse("2026-12-30T13:30:00Z");

  private final EventCalendar calendar = mock(EventCalendar.class);

  @Test
  void onlyNewsThatMovedPricesPausesTrading() {
    store("")
        .save(
            List.of(
                event("CPI m/m", "High", RELEASE),
                event("Unemployment Claims", "High", RELEASE),
                event("Core PPI m/m", "Medium", RELEASE),
                event("Fed Chair Speaks", "High", RELEASE),
                event("Crude Oil Inventories", "Low", RELEASE)),
            NOW);

    assertThat(stored())
        .extracting(FeedEvent::title, FeedEvent::impact)
        .containsExactly(
            tuple("US CPI m/m", EventImpact.HIGH),
            tuple("US Unemployment Claims", EventImpact.MEDIUM),
            tuple("US Core PPI m/m", EventImpact.MEDIUM),
            tuple("US Fed Chair Speaks", EventImpact.HIGH));
  }

  @Test
  void aNewTimeOnTheSameDayKeepsTheId() {
    store("")
        .save(
            List.of(
                event("CPI m/m", "High", RELEASE),
                event("CPI m/m", "High", RELEASE.plusSeconds(1800))),
            NOW);

    assertThat(stored())
        .extracting(FeedEvent::externalId)
        .containsOnly("ff:USD:CPI m/m:2026-12-30");
  }

  @Test
  void leavesOutNewsWithoutATime() {
    store("")
        .save(
            List.of(event("Fed Chair Speaks", "High", Instant.parse("2026-12-30T05:00:00Z"))), NOW);

    verifyNoInteractions(calendar);
  }

  @Test
  void theFeedWithAKeyGoesFirst() {
    store("key").save(List.of(event("CPI m/m", "High", RELEASE)), NOW);

    verifyNoInteractions(calendar);
  }

  @Test
  void aDatabaseProblemDoesNotStopTheAlerts() {
    when(calendar.syncFeed(any(), any(), any())).thenThrow(new IllegalStateException("down"));

    assertThatCode(() -> store("").save(List.of(event("CPI m/m", "High", RELEASE)), NOW))
        .doesNotThrowAnyException();
  }

  /** What was handed to the calendar. */
  @SuppressWarnings("unchecked")
  private List<FeedEvent> stored() {
    ArgumentCaptor<List<FeedEvent>> events = ArgumentCaptor.forClass(List.class);
    verify(calendar).syncFeed(events.capture(), eq(NOW.plus(Duration.ofHours(2))), eq(NOW));
    return events.getValue();
  }

  /** A store with or without a key for the other feed. */
  private WeekCalendarStore store(String key) {
    return new WeekCalendarStore(
        calendar,
        new NewsImpactService(),
        new CalendarFeedSettings(
            key, "https://fc", List.of("US"), "high", Duration.ofHours(12), Duration.ofHours(2)));
  }

  /** One US release. */
  private static WeekEvent event(String title, String impact, Instant time) {
    return new WeekEvent(title, "USD", time, impact, "", "");
  }
}
