package ai.tradepilot.api.signals;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ai.tradepilot.analysis.judge.claude.AiBudgetStatus;
import ai.tradepilot.analysis.judge.claude.DailyAiBudget;
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.signal.targetcheck.TargetCheck;
import ai.tradepilot.signal.targetcheck.TargetCheckReport;
import ai.tradepilot.signal.targetcheck.TargetCheckRow;
import ai.tradepilot.signal.timeframe.SignalTimeframeChoice;
import ai.tradepilot.signal.timeframe.SignalTimeframeService;
import java.math.BigDecimal;
import java.security.Principal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/** Web-layer tests of {@link SignalSettingsController} with mocked modules. */
class SignalSettingsControllerTest {

  private static final UUID USER = UUID.fromString("00000000-0000-0000-0000-000000000001");
  private static final Principal PRINCIPAL = USER::toString;
  private static final Instant NOW = Instant.parse("2026-12-09T10:00:00Z");

  private final SignalTimeframeService timeframes = mock(SignalTimeframeService.class);
  private final TargetCheck targetCheck = mock(TargetCheck.class);
  private final DailyAiBudget budget = mock(DailyAiBudget.class);
  private MockMvc mvc;

  @BeforeEach
  void setUp() {
    when(timeframes.all())
        .thenReturn(
            List.of(
                new SignalTimeframeChoice("BTCUSD", Timeframe.M15, null),
                new SignalTimeframeChoice("XAUTUSD", Timeframe.H1, null)));
    when(budget.status())
        .thenReturn(
            new AiBudgetStatus(
                new BigDecimal("5"), new BigDecimal("1.20"), 30, new BigDecimal("0.0400")));
    mvc =
        MockMvcBuilders.standaloneSetup(
                new SignalSettingsController(timeframes, targetCheck, budget))
            .build();
  }

  @Test
  void showsEachInstrumentsCandleSizeAndWhatADayCosts() throws Exception {
    mvc.perform(get("/api/v1/signals/timeframes").principal(PRINCIPAL))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.choices[0]").value("15m"))
        .andExpect(jsonPath("$.instruments[0].timeframe").value("15m"))
        .andExpect(jsonPath("$.instruments[0].chosen").value(false))
        .andExpect(jsonPath("$.aiCallsNeeded").value(120))
        .andExpect(jsonPath("$.aiDailyCostEstimate").value(4.80))
        .andExpect(jsonPath("$.aiDollarsPerDay").value(5));
  }

  @Test
  void choosesACandleSizeForOneInstrument() throws Exception {
    mvc.perform(
            put("/api/v1/signals/timeframes/btcusd")
                .principal(PRINCIPAL)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"timeframe\":\"4h\"}"))
        .andExpect(status().isOk());

    verify(timeframes).choose("BTCUSD", Timeframe.H4, USER);
  }

  @Test
  void rejectsAnUnknownCandleSize() throws Exception {
    mvc.perform(
            put("/api/v1/signals/timeframes/BTCUSD")
                .principal(PRINCIPAL)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"timeframe\":\"7m\"}"))
        .andExpect(status().isBadRequest());
  }

  @Test
  void runsTheTargetCheckWithTheDefaultPoints() throws Exception {
    when(targetCheck.defaultPoints("BTCUSD")).thenReturn(new BigDecimal("200"));
    when(targetCheck.run(eq("BTCUSD"), any()))
        .thenReturn(
            new TargetCheckReport(
                "BTCUSD",
                new BigDecimal("200"),
                NOW.minusSeconds(86_400),
                NOW,
                List.of(),
                TargetCheckRow.empty()));

    mvc.perform(get("/api/v1/signals/target-check?symbol=BTCUSD").principal(PRINCIPAL))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.points").value(200))
        .andExpect(jsonPath("$.signals.setups").value(0));
  }

  @Test
  void needsPointsWhenTheInstrumentHasNoDefault() throws Exception {
    mvc.perform(get("/api/v1/signals/target-check?symbol=XAUTUSD").principal(PRINCIPAL))
        .andExpect(status().isBadRequest());
  }
}
