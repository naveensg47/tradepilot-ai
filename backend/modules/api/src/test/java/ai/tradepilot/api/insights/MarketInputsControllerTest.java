package ai.tradepilot.api.insights;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ai.tradepilot.context.alerts.NewsAlert;
import ai.tradepilot.context.alerts.NewsAlertService;
import ai.tradepilot.context.alerts.WeekEvent;
import ai.tradepilot.context.inputs.MarketInputs;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/** Web-layer tests of {@link MarketInputsController} with mocked inputs. */
class MarketInputsControllerTest {

  static final Instant NOW = Instant.parse("2026-12-11T13:20:00Z");

  private final MarketInputs inputs = mock(MarketInputs.class);
  private final NewsAlertService alerts = mock(NewsAlertService.class);
  private final MockMvc mvc =
      MockMvcBuilders.standaloneSetup(
              new MarketInputsController(inputs, alerts, Clock.fixed(NOW, ZoneOffset.UTC)))
          .build();

  @Test
  void showsTheLinesAndTheAlerts() throws Exception {
    when(inputs.lines("XAUTUSD")).thenReturn(List.of("- US dollar index 99.12: -0.28% today"));
    when(alerts.alerts(any()))
        .thenReturn(
            List.of(
                new NewsAlert(
                    new WeekEvent(
                        "CPI m/m",
                        "USD",
                        Instant.parse("2026-12-11T13:30:00Z"),
                        "High",
                        "0.3%",
                        "0.2%"),
                    NewsAlert.State.UPCOMING,
                    10)));

    mvc.perform(get("/api/v1/insights/market-inputs"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.symbol").value("XAUTUSD"))
        .andExpect(jsonPath("$.lines[0]").value("- US dollar index 99.12: -0.28% today"))
        .andExpect(jsonPath("$.alerts[0].title").value("CPI m/m"))
        .andExpect(jsonPath("$.alerts[0].state").value("UPCOMING"))
        .andExpect(jsonPath("$.alerts[0].minutes").value(10));
  }
}
