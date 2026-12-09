package ai.tradepilot.context.news;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import ai.tradepilot.common.domain.FearGreed;
import ai.tradepilot.common.domain.MarketNews;
import ai.tradepilot.common.domain.NewsHeadline;
import ai.tradepilot.common.domain.UpcomingEvent;
import ai.tradepilot.context.calendar.EconomicEvent;
import ai.tradepilot.context.calendar.EventCalendar;
import ai.tradepilot.context.calendar.EventImpact;
import ai.tradepilot.context.http.ContextHttp;
import ai.tradepilot.context.http.FeedException;
import ai.tradepilot.context.sentiment.FearGreedService;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Unit tests for headline matching, age limits and feed failures. */
class NewsServiceTest {

  private static final Instant NOW = Instant.parse("2026-12-09T12:00:00Z");
  private static final String URL_A = "https://a.test/rss";
  private static final String URL_B = "https://b.test/rss";

  private final ContextHttp http = mock(ContextHttp.class);
  private final FearGreedService fearGreed = mock(FearGreedService.class);
  private final EventCalendar calendar = mock(EventCalendar.class);
  private NewsService service;

  @BeforeEach
  void setUp() {
    NewsSettings settings =
        new NewsSettings(
            true,
            List.of(new NewsSettings.Feed("A", URL_A), new NewsSettings.Feed("B", URL_B)),
            Map.of("BTCUSD", List.of("bitcoin", "btc"), "XAUTUSD", List.of("gold")),
            3,
            Duration.ofHours(12),
            Duration.ofMinutes(10),
            Duration.ofHours(6));
    service =
        new NewsService(http, settings, fearGreed, calendar, Clock.fixed(NOW, ZoneOffset.UTC));
    when(fearGreed.forSymbol("BTCUSD"))
        .thenReturn(Optional.of(new FearGreed(25, "Extreme Fear", NOW)));
    when(fearGreed.forSymbol("XAUTUSD")).thenReturn(Optional.empty());
  }

  @Test
  void matchesWholeWordsNewestFirstWithoutDuplicates() {
    feed(
        URL_A,
        item("Bitcoin ETF sees record inflows", "2026-12-09T11:00:00Z"),
        item("BTC slides below support", "2026-12-09T11:30:00Z"),
        item("Golden Globes nominations", "2026-12-09T11:40:00Z"),
        item("Old bitcoin story", "2026-12-09T01:00:00Z"));
    feed(URL_B, item("bitcoin etf sees record inflows", "2026-12-09T10:00:00Z"));

    service.refresh();
    MarketNews btc = service.forSymbol("BTCUSD");

    assertThat(btc.headlines())
        .extracting(NewsHeadline::title)
        .containsExactly(
            "BTC slides below support", "Bitcoin ETF sees record inflows", "Old bitcoin story");
    assertThat(btc.fearGreed().value()).isEqualTo(25);
    assertThat(service.forSymbol("XAUTUSD").headlines()).isEmpty();
  }

  @Test
  void includesHighImpactEventsWithinTheHorizon() {
    Instant cpi = NOW.plus(Duration.ofHours(2));
    when(calendar.highImpactBetween(NOW, NOW.plus(Duration.ofHours(6))))
        .thenReturn(
            List.of(new EconomicEvent(1L, "US CPI", cpi, EventImpact.HIGH, "FEED", null, NOW)));

    assertThat(service.forSymbol("XAUTUSD").upcomingEvents())
        .containsExactly(new UpcomingEvent("US CPI", cpi));
  }

  @Test
  void dropsHeadlinesOlderThanTheLimitOrFromTheFuture() {
    feed(
        URL_A,
        item("Gold rally fades", "2026-12-08T23:00:00Z"),
        item("Gold far future", "2026-12-09T13:00:00Z"),
        item("Gold slips", "2026-12-09T11:59:00Z"));
    feed(URL_B);

    service.refresh();

    assertThat(service.forSymbol("XAUTUSD").headlines())
        .extracting(NewsHeadline::title)
        .containsExactly("Gold slips");
  }

  @Test
  void aFailingFeedKeepsItsLastHeadlines() {
    feed(URL_A, item("Bitcoin steady", "2026-12-09T11:00:00Z"));
    feed(URL_B);
    service.refresh();

    when(http.get(eq(URL_A), anyMap())).thenThrow(new FeedException("a.test unreachable"));
    service.refresh();

    assertThat(service.forSymbol("BTCUSD").headlines()).hasSize(1);
  }

  /** Makes the stub answer one URL with an RSS document. */
  private void feed(String url, String... items) {
    String rss = "<rss><channel>" + String.join("", items) + "</channel></rss>";
    when(http.get(eq(url), anyMap())).thenReturn(rss.getBytes(StandardCharsets.UTF_8));
  }

  /** One RSS item. */
  private static String item(String title, String isoTime) {
    String date =
        java.time.format.DateTimeFormatter.RFC_1123_DATE_TIME.format(
            Instant.parse(isoTime).atOffset(ZoneOffset.UTC));
    return "<item><title>" + title + "</title><pubDate>" + date + "</pubDate></item>";
  }
}
