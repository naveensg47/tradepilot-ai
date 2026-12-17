package ai.tradepilot.api.signals;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ai.tradepilot.risk.quality.SetupQualitySettings;
import ai.tradepilot.signal.ailed.AiLedSettings;
import java.math.BigDecimal;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/** Web-layer tests of {@link SignalPolicyController}. */
class SignalPolicyControllerTest {

  /** The configured share is shown as configured, not as a fixed half. */
  @Test
  void showsTheConfiguredPolicy() throws Exception {
    AiLedSettings d = AiLedSettings.defaults();
    AiLedSettings ai =
        new AiLedSettings(
            true,
            List.of("XAUTUSD", "BTCUSD"),
            Duration.ofMinutes(15),
            Duration.ofMinutes(10),
            d.fastWindows(),
            d.bigCandleAtr(),
            d.baseTimeframe(),
            d.contextTimeframes(),
            d.budgetShare(),
            d.minFirstTargetPoints(),
            d.costPoints(),
            d.tp1CostMultiple(),
            Map.of("BTCUSD", Duration.ofHours(1)),
            d.openReserveDollars());
    SetupQualitySettings quality =
        new SetupQualitySettings(true, 4, 75, false, new BigDecimal("0.35"));

    MockMvcBuilders.standaloneSetup(new SignalPolicyController(ai, quality))
        .build()
        .perform(get("/api/v1/signals/policy"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.aiReads.everyMinutes").value(15))
        .andExpect(jsonPath("$.aiReads.fastEveryMinutes").value(10))
        .andExpect(jsonPath("$.aiReads.everyMinutesBySymbol.BTCUSD").value(60))
        .andExpect(jsonPath("$.aiReads.fastWindows[0]").isString())
        .andExpect(jsonPath("$.setupQuality.standardSharePct").value(35))
        .andExpect(jsonPath("$.setupQuality.needBigPicture").value(false));
  }

  /** Grading off is reported as off. */
  @Test
  void gradingOffIsShown() throws Exception {
    SetupQualitySettings off = new SetupQualitySettings(false, 4, 75, true, new BigDecimal("0.5"));

    MockMvcBuilders.standaloneSetup(new SignalPolicyController(AiLedSettings.defaults(), off))
        .build()
        .perform(get("/api/v1/signals/policy"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.setupQuality.enabled").value(false))
        .andExpect(jsonPath("$.setupQuality.standardSharePct").value(50));
  }
}
