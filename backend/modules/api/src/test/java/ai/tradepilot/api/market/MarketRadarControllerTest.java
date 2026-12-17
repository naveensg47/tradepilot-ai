package ai.tradepilot.api.market;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ai.tradepilot.analysis.priceaction.PriceActionSetupKind;
import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.signal.radar.MarketRadar;
import ai.tradepilot.signal.radar.RadarFrame;
import ai.tradepilot.signal.radar.RadarReading;
import ai.tradepilot.signal.radar.RadarSetup;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/** Web-layer tests of {@link MarketRadarController} with a mocked radar (R15). */
class MarketRadarControllerTest {

  private final MarketRadar radar = mock(MarketRadar.class);
  private final MockMvc mvc =
      MockMvcBuilders.standaloneSetup(new MarketRadarController(radar)).build();

  @Test
  void sendsFramesSetupsAndMissingContext() throws Exception {
    RadarReading reading =
        new RadarReading(
            "XAUTUSD",
            Instant.parse("2026-12-17T09:07:30Z"),
            List.of(
                new RadarFrame("1m", 240, "rising", true, List.of()),
                new RadarFrame("3m", 79, "rising", true, List.of("1 3m bar(s) skipped")),
                new RadarFrame("5m", 120, "rising", true, List.of())),
            List.of(
                new RadarSetup(
                    Direction.SHORT,
                    PriceActionSetupKind.LIQUIDITY_SWEEP,
                    List.of("1m", "3m"),
                    2650.25,
                    0,
                    "Swept the high")),
            false,
            false,
            null);
    when(radar.readAll()).thenReturn(List.of(reading));

    mvc.perform(get("/api/v1/market/radar"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].symbol").value("XAUTUSD"))
        .andExpect(jsonPath("$[0].complete").value(false))
        .andExpect(jsonPath("$[0].frames[1].missing[0]").value("1 3m bar(s) skipped"))
        .andExpect(jsonPath("$[0].setups[0].direction").value("SHORT"))
        .andExpect(jsonPath("$[0].setups[0].timeframes[1]").value("3m"))
        .andExpect(jsonPath("$[0].setups[0].stop").value("2650.25"))
        .andExpect(jsonPath("$[0].setups[0].target").doesNotExist());
  }
}
