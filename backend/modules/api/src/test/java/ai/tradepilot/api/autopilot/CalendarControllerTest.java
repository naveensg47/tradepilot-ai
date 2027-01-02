package ai.tradepilot.api.autopilot;

import static org.hamcrest.Matchers.hasSize;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ai.tradepilot.context.alerts.NewsAlertService;
import ai.tradepilot.context.alerts.NewsOutlook;
import ai.tradepilot.context.calendar.EconomicEvent;
import ai.tradepilot.context.calendar.EventCalendar;
import ai.tradepilot.context.calendar.EventImpact;
import ai.tradepilot.context.impact.NewsImpactService;
import ai.tradepilot.context.impact.NewsKind;
import ai.tradepilot.context.impact.NewsSurpriseService;
import ai.tradepilot.risk.discipline.DisciplineEngine;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/** Web-layer tests of the reading part of {@link CalendarController}. */
class CalendarControllerTest {

  private static final Instant NOW = Instant.parse("2026-12-28T06:00:00Z");

  private final EventCalendar calendar = mock(EventCalendar.class);
  private final NewsAlertService alerts = mock(NewsAlertService.class);
  private final MockMvc mvc =
      MockMvcBuilders.standaloneSetup(
              new CalendarController(
                  calendar,
                  new NewsImpactService(),
                  alerts,
                  mock(DisciplineEngine.class),
                  Clock.fixed(NOW, ZoneOffset.UTC)))
          .build();

  @Test
  void eventsSayWhichKindOfNewsTheyAre() throws Exception {
    when(calendar.between(any(), any()))
        .thenReturn(List.of(event(1L, "US CPI m/m"), event(2L, "US Fed Chair Speaks")));

    mvc.perform(get("/api/v1/calendar/events"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].kind").value("CPI"))
        .andExpect(jsonPath("$[0].impact").value("HIGH"))
        .andExpect(jsonPath("$[1].kind").isEmpty());
  }

  @Test
  void listsThePastOfEveryKind() throws Exception {
    mvc.perform(get("/api/v1/calendar/impact"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$", hasSize(NewsKind.values().length)))
        .andExpect(jsonPath("$[0].level").value("BIG"))
        .andExpect(jsonPath("$[0].markets", hasSize(2)))
        .andExpect(jsonPath("$[0].releases[0].symbol").isNotEmpty());
  }

  @Test
  void saysWhatEitherSideOfTheForecastDid() throws Exception {
    when(alerts.outlook(NOW))
        .thenReturn(
            List.of(
                new NewsOutlook(
                    "Core CPI m/m",
                    NOW.plusSeconds(3600),
                    "0.3%",
                    "0.2%",
                    new NewsSurpriseService().of("Core CPI m/m"))));

    mvc.perform(get("/api/v1/calendar/outlook"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].kind").value("CPI"))
        .andExpect(jsonPath("$[0].forecast").value("0.3%"))
        .andExpect(jsonPath("$[0].sides", hasSize(4)))
        .andExpect(jsonPath("$[0].sides[0].symbol").value("BTCUSD"))
        .andExpect(jsonPath("$[0].sides[0].usual").value("DOWN"));
  }

  /** A feed event an hour away. */
  private static EconomicEvent event(long id, String title) {
    return new EconomicEvent(id, title, NOW.plusSeconds(3600), EventImpact.HIGH, "FEED", null, NOW);
  }
}
