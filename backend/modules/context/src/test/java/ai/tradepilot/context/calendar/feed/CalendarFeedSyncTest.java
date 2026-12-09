package ai.tradepilot.context.calendar.feed;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import ai.tradepilot.context.calendar.EventCalendar;
import ai.tradepilot.context.calendar.EventImpact;
import ai.tradepilot.context.calendar.FeedEvent;
import ai.tradepilot.context.http.ContextHttp;
import ai.tradepilot.context.http.FeedException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import tools.jackson.databind.json.JsonMapper;

/** Unit tests for the calendar feed parser and its call-saving sync schedule. */
class CalendarFeedSyncTest {

  /** A Wednesday. */
  private static final Instant WEDNESDAY = Instant.parse("2026-12-09T06:00:00Z");

  private static final Instant FRIDAY = Instant.parse("2026-12-11T06:00:00Z");
  private static final String URL = "https://fc.test/week";
  private static final String ANSWER =
      """
      {"events":[
        {"id":"e1","title":"CPI m/m","country":"US","impact":"high",
         "release_at_utc":"2026-12-10T13:30:00+00:00","all_day":false},
        {"id":"e2","title":"Bank Holiday","country":"US","impact":"high",
         "release_at_utc":"2026-12-11T00:00:00+00:00","all_day":true},
        {"id":"e3","title":"US FOMC Statement","country":"US","impact":"high",
         "release_at_utc":"2026-12-10T19:00:00+00:00","all_day":false},
        {"id":"","title":"No id","country":"US","impact":"high",
         "release_at_utc":"2026-12-10T19:00:00+00:00"}],
       "attribution":{"text":"Data by FinanceCalendar"}}
      """;

  private final ContextHttp http = mock(ContextHttp.class);
  private final EventCalendar calendar = mock(EventCalendar.class);
  private final FinanceCalendarParser parser =
      new FinanceCalendarParser(JsonMapper.builder().build());

  @Test
  void parserKeepsTimedEventsAndPrefixesTheCountry() {
    List<FeedEvent> events = parser.parse(ANSWER.getBytes(StandardCharsets.UTF_8));

    assertThat(events)
        .extracting(FeedEvent::externalId, FeedEvent::title, FeedEvent::impact)
        .containsExactly(
            org.assertj.core.groups.Tuple.tuple("e1", "US CPI m/m", EventImpact.HIGH),
            org.assertj.core.groups.Tuple.tuple("e3", "US FOMC Statement", EventImpact.HIGH));
    assertThat(events.get(0).eventTime()).isEqualTo(Instant.parse("2026-12-10T13:30:00Z"));
  }

  @Test
  void offWithoutAKey() {
    sync("", WEDNESDAY).syncIfDue();

    verifyNoInteractions(http, calendar);
  }

  @Test
  void skipsWhileTheLastSyncIsRecent() {
    when(calendar.lastFeedSync()).thenReturn(Optional.of(WEDNESDAY.minus(Duration.ofHours(3))));

    sync("key", WEDNESDAY).syncIfDue();

    verifyNoInteractions(http);
  }

  @Test
  void midweekSyncCallsOnceWithTheKeyInAHeaderAndLocksNearEvents() {
    when(calendar.lastFeedSync()).thenReturn(Optional.empty());
    when(http.get(anyString(), anyMap())).thenReturn(ANSWER.getBytes(StandardCharsets.UTF_8));

    sync("secret", WEDNESDAY).syncIfDue();

    ArgumentCaptor<String> url = ArgumentCaptor.forClass(String.class);
    verify(http)
        .get(url.capture(), eq(Map.of("X-API-Key", "secret", "Accept", "application/json")));
    assertThat(url.getValue()).isEqualTo(URL + "?impact=high&country=US").doesNotContain("secret");
    verify(calendar).syncFeed(any(), eq(WEDNESDAY.plus(Duration.ofHours(2))), eq(WEDNESDAY));
  }

  @Test
  void fridayAlsoFetchesNextWeek() {
    when(calendar.lastFeedSync()).thenReturn(Optional.empty());
    when(http.get(anyString(), anyMap())).thenReturn(ANSWER.getBytes(StandardCharsets.UTF_8));

    sync("key", FRIDAY).syncIfDue();

    verify(http).get(eq(URL + "?impact=high&country=US&which=next"), anyMap());
  }

  @Test
  void feedFailureStoresNothing() {
    when(calendar.lastFeedSync()).thenReturn(Optional.empty());
    when(http.get(anyString(), anyMap())).thenThrow(new FeedException("HTTP 429 from fc.test"));

    assertThat(sync("key", WEDNESDAY).sync(WEDNESDAY)).isEqualTo(-1);
    verify(calendar, never()).syncFeed(any(), any(), any());
  }

  /** Builds the sync with a key and a fixed clock. */
  private CalendarFeedSync sync(String key, Instant now) {
    CalendarFeedSettings settings =
        new CalendarFeedSettings(
            key, URL, List.of("US"), "high", Duration.ofHours(12), Duration.ofHours(2));
    return new CalendarFeedSync(http, parser, calendar, settings, Clock.fixed(now, ZoneOffset.UTC));
  }
}
