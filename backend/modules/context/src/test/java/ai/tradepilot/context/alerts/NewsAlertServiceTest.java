package ai.tradepilot.context.alerts;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import ai.tradepilot.context.http.ContextHttp;
import ai.tradepilot.context.impact.NewsImpactService;
import ai.tradepilot.context.impact.NewsSurpriseService;
import ai.tradepilot.context.impact.SurpriseEffect;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

/** Unit tests of {@link NewsAlertService}. */
class NewsAlertServiceTest {

  static final String WEEK =
      """
      [{"title":"CPI m/m","country":"USD","date":"2026-12-11T08:30:00-05:00","impact":"High",
        "forecast":"0.3%","previous":"0.2%"},
       {"title":"Retail Sales m/m","country":"USD","date":"2026-12-11T10:00:00-05:00",
        "impact":"High","forecast":"","previous":"0.4%"},
       {"title":"Bank Holiday","country":"USD","date":"2026-12-11T00:00:00-05:00",
        "impact":"Holiday","forecast":"","previous":""},
       {"title":"GDP q/q","country":"EUR","date":"2026-12-11T09:00:00-05:00","impact":"High",
        "forecast":"0.1%","previous":"0.1%"},
       {"title":"Fed Chair Speaks","country":"USD","date":"2026-12-14T13:00:00-05:00",
        "impact":"High","forecast":"","previous":""}]
      """;

  private final ContextHttp http = mock(ContextHttp.class);
  private final WeekCalendarStore store = mock(WeekCalendarStore.class);
  private NewsAlertService service;

  @BeforeEach
  void setUp() {
    service =
        new NewsAlertService(
            http,
            new NewsAlertSettings(
                true,
                "https://cal",
                List.of("USD"),
                List.of("High"),
                Duration.ofMinutes(30),
                Duration.ofMinutes(45),
                Duration.ofHours(6)),
            JsonMapper.builder().build(),
            store,
            new NewsImpactService(),
            new NewsSurpriseService(),
            Clock.fixed(Instant.parse("2026-12-11T13:20:00Z"), ZoneOffset.UTC));
    when(http.get(anyString(), anyMap())).thenReturn(WEEK.getBytes(StandardCharsets.UTF_8));
    service.refresh();
  }

  @Test
  void keepsOnlyTheChosenCountries() {
    assertThat(service.parse(WEEK.getBytes(StandardCharsets.UTF_8)))
        .extracting(WeekEvent::title)
        .containsExactly("Bank Holiday", "CPI m/m", "Retail Sales m/m", "Fed Chair Speaks");
  }

  @Test
  void theCalendarGetsTheWholeWeek() {
    verify(store)
        .save(argThat(week -> week.size() == 4), eq(Instant.parse("2026-12-11T13:20:00Z")));
  }

  @Test
  void warnsBeforeAReleaseAndListsLaterOnes() {
    List<String> lines = service.lines("XAUTUSD", Instant.parse("2026-12-11T13:20:00Z"));

    assertThat(lines.get(0))
        .startsWith(
            "- HIGH-IMPACT NEWS ALERT: USD CPI m/m (forecast 0.3%, previous 0.2%) in 10 min");
    assertThat(lines.get(1)).startsWith("- past effect of US inflation (CPI) here");
    assertThat(lines.get(2))
        .isEqualTo(
            "- high-impact releases later (UTC): Fri 15:00 USD Retail Sales m/m (previous 0.4%)");
  }

  @Test
  void tellsBothSidesOfAForecastThatWasMeasured() {
    String jobs =
        """
        [{"title":"Non-Farm Employment Change","country":"USD","date":"2026-12-11T20:00:00-05:00",
          "impact":"High","forecast":"160K","previous":"228K"},
         {"title":"Unemployment Rate","country":"USD","date":"2026-12-11T20:00:00-05:00",
          "impact":"High","forecast":"4.2%","previous":"4.1%"}]
        """;
    when(http.get(anyString(), anyMap())).thenReturn(jobs.getBytes(StandardCharsets.UTF_8));
    service.refresh();
    Instant now = Instant.parse("2026-12-11T20:00:00Z");

    assertThat(service.lines("XAUTUSD", now))
        .filteredOn(l -> l.startsWith("- what the result did"))
        .singleElement()
        .asString()
        .contains("forecast 160K", "above forecast: higher after 15 min in", "below forecast:");
    NewsOutlook outlook = service.outlook(now).getFirst();
    assertThat(service.outlook(now)).hasSize(1);
    assertThat(outlook.forecast()).isEqualTo("160K");
    assertThat(outlook.effects())
        .filteredOn(e -> e.symbol().equals("XAUTUSD"))
        .extracting(SurpriseEffect::usual)
        .containsExactly(SurpriseEffect.Usual.DOWN, SurpriseEffect.Usual.UP);
    assertThat(service.outlook(Instant.parse("2026-12-12T01:00:00Z"))).isEmpty();
  }

  @Test
  void saysWhatWasJustReleased() {
    List<NewsAlert> alerts = service.alerts(Instant.parse("2026-12-11T13:42:00Z"));

    assertThat(alerts).hasSize(1);
    assertThat(alerts.get(0).state()).isEqualTo(NewsAlert.State.JUST_RELEASED);
    assertThat(alerts.get(0).line()).startsWith("- JUST RELEASED 12 min ago: USD CPI m/m");
    assertThat(service.alerts(Instant.parse("2026-12-11T15:00:00Z")).get(0).event().title())
        .isEqualTo("Retail Sales m/m");
    service.check();
  }
}
