package ai.tradepilot.api.autopilot;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ai.tradepilot.risk.discipline.DisciplineProperties;
import ai.tradepilot.risk.discipline.DisciplineSetting;
import ai.tradepilot.risk.discipline.DisciplineSettings;
import ai.tradepilot.risk.discipline.DisciplineSettingsService;
import ai.tradepilot.risk.discipline.SettingsChangeResult;
import ai.tradepilot.risk.discipline.TradingMood;
import ai.tradepilot.risk.quality.SetupQualitySettings;
import ai.tradepilot.signal.SignalSettings;
import java.math.BigDecimal;
import java.security.Principal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/** Web-layer tests of {@link TradingMoodController} with mocked settings (ADR-0132). */
class TradingMoodControllerTest {

  private static final UUID USER = UUID.randomUUID();
  private static final Principal ME = USER::toString;

  private final DisciplineSettingsService service = mock(DisciplineSettingsService.class);
  private final SignalSettings signals = mock(SignalSettings.class);
  private final MockMvc mvc =
      MockMvcBuilders.standaloneSetup(
              new TradingMoodController(
                  service,
                  DisciplineProperties.defaults(),
                  signals,
                  SetupQualitySettings.defaults(),
                  Clock.fixed(Instant.parse("2026-12-25T06:00:00Z"), ZoneOffset.UTC)))
          .build();

  /** Signals ask for 3%, as in application.yml. */
  @BeforeEach
  void signalsAskForThreePercent() {
    when(signals.riskPct()).thenReturn(new BigDecimal("3"));
  }

  /** Limits with a 30% risk setting, far above the 3% a signal asks for. */
  private static SettingsChangeResult highRisk() {
    return new SettingsChangeResult(
        DisciplineSettings.defaults().with(DisciplineSetting.RISK_PCT, new BigDecimal("30")),
        List.of(),
        List.of());
  }

  @Test
  void theRiskShownIsWhatATradeReallyRisks() throws Exception {
    when(service.view(USER)).thenReturn(highRisk());

    mvc.perform(get("/api/v1/discipline/mood").principal(ME))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.risk.limit").value("30"))
        .andExpect(jsonPath("$.risk.bestSetup").value("3"))
        .andExpect(jsonPath("$.risk.otherSetups").value("1.5"))
        .andExpect(jsonPath("$.moods[0].key").value("CALM"))
        .andExpect(jsonPath("$.moods[0].risk.bestSetup").value("1"))
        .andExpect(jsonPath("$.moods[0].risk.otherSetups").value("0.5"))
        .andExpect(jsonPath("$.nextReset").exists());
    verify(service, never()).update(any(), any());
  }

  @Test
  void pickingSavesTheMoodsLimits() throws Exception {
    when(service.update(USER, TradingMood.CALM.limits())).thenReturn(highRisk());

    mvc.perform(
            put("/api/v1/discipline/mood")
                .principal(ME)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"mood\":\"CALM\"}"))
        .andExpect(status().isOk());

    verify(service).update(USER, TradingMood.CALM.limits());
  }

  @Test
  void anUnknownMoodIsABadRequest() throws Exception {
    for (String body : List.of("{\"mood\":\"WILD\"}", "{}")) {
      mvc.perform(
              put("/api/v1/discipline/mood")
                  .principal(ME)
                  .contentType(MediaType.APPLICATION_JSON)
                  .content(body))
          .andExpect(status().isBadRequest());
    }
    verify(service, never()).update(any(), any());
  }
}
