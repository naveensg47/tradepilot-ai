package ai.tradepilot.api.signals;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ai.tradepilot.analysis.judge.claude.AiBudgetStatus;
import ai.tradepilot.analysis.judge.claude.DailyAiBudget;
import ai.tradepilot.common.domain.TradingStyle;
import ai.tradepilot.signal.live.LiveAnalysisService;
import ai.tradepilot.signal.style.StyleChoice;
import ai.tradepilot.signal.style.TradeTypeSettings;
import ai.tradepilot.signal.style.TradingStyleService;
import ai.tradepilot.signal.style.TradingStyleSettings;
import ai.tradepilot.signal.targetcheck.TargetCheck;
import ai.tradepilot.signal.targetcheck.TargetCheckReport;
import ai.tradepilot.signal.targetcheck.TargetCheckRow;
import java.math.BigDecimal;
import java.security.Principal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/** Web-layer tests of {@link SignalSettingsController} with mocked modules. */
class SignalSettingsControllerTest {

  private static final UUID USER = UUID.fromString("00000000-0000-0000-0000-000000000001");
  private static final TradeTypeSettings TYPES =
      new TradeTypeSettings(
          true, List.of(), Map.of("BTCUSD", List.of(TradingStyle.INTRADAY, TradingStyle.SWING)));
  private static final Principal PRINCIPAL = USER::toString;
  private static final Instant NOW = Instant.parse("2026-12-09T10:00:00Z");

  private final TradingStyleService styles = mock(TradingStyleService.class);
  private final LiveAnalysisService live = mock(LiveAnalysisService.class);
  private final TargetCheck targetCheck = mock(TargetCheck.class);
  private final DailyAiBudget budget = mock(DailyAiBudget.class);
  private MockMvc mvc;

  @BeforeEach
  void setUp() {
    when(styles.settings()).thenReturn(TradingStyleSettings.defaultSettings());
    when(styles.all())
        .thenReturn(
            List.of(
                new StyleChoice("BTCUSD", TradingStyle.SCALP, null),
                new StyleChoice("XAUTUSD", TradingStyle.SWING, NOW)));
    when(budget.status())
        .thenReturn(
            new AiBudgetStatus(
                new BigDecimal("5"), new BigDecimal("1.20"), 30, new BigDecimal("0.0400")));
    mvc =
        MockMvcBuilders.standaloneSetup(
                new SignalSettingsController(styles, targetCheck, budget, live, TYPES))
            .build();
  }

  @Test
  void showsTheStylesAndEachInstrumentsChoice() throws Exception {
    mvc.perform(get("/api/v1/signals/styles").principal(PRINCIPAL))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.styles[0].name").value("SCALP"))
        .andExpect(jsonPath("$.styles[0].timeframe").value("5m"))
        .andExpect(jsonPath("$.instruments[0].style").value("SCALP"))
        .andExpect(jsonPath("$.instruments[0].targetPoints").value(200))
        .andExpect(jsonPath("$.instruments[0].chosen").value(false))
        .andExpect(jsonPath("$.instruments[1].timeframe").value("1h"))
        .andExpect(jsonPath("$.instruments[1].targetPoints").doesNotExist())
        .andExpect(jsonPath("$.instruments[1].scalpTargetPoints").value(10))
        .andExpect(jsonPath("$.instruments[0].scalpsOff").isNotEmpty())
        .andExpect(jsonPath("$.instruments[1].scalpsOff").isEmpty())
        .andExpect(jsonPath("$.aiDollarsPerDay").value(5));
  }

  @Test
  void choosesAStyleForOneInstrument() throws Exception {
    mvc.perform(
            put("/api/v1/signals/styles/btcusd")
                .principal(PRINCIPAL)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"style\":\"intraday\"}"))
        .andExpect(status().isOk());

    verify(styles).choose("BTCUSD", TradingStyle.INTRADAY, USER);
  }

  @Test
  void rejectsAnUnknownStyle() throws Exception {
    mvc.perform(
            put("/api/v1/signals/styles/BTCUSD")
                .principal(PRINCIPAL)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"style\":\"yolo\"}"))
        .andExpect(status().isBadRequest());
  }

  @Test
  void analyseNowAnswers409WhileHistoryIsMissing() throws Exception {
    when(live.analyse("BTCUSD")).thenThrow(new IllegalStateException("Only 10 5m candles"));

    mvc.perform(post("/api/v1/signals/analyse/btcusd").principal(PRINCIPAL))
        .andExpect(status().isConflict());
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
