package ai.tradepilot.api.insights;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ai.tradepilot.analysis.secondlook.SecondLookVerdict;
import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.signal.ailed.AiLedSettings;
import ai.tradepilot.signal.secondlook.SecondLook;
import ai.tradepilot.signal.secondlook.SecondLookOutcome;
import ai.tradepilot.signal.secondlook.SecondLookRepository;
import ai.tradepilot.signal.secondlook.SecondLookSettings;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/** Web-layer tests of {@link SecondLookController} (ADR-0134). */
class SecondLookControllerTest {

  private final SecondLookRepository looks = mock(SecondLookRepository.class);
  private final MockMvc mvc =
      MockMvcBuilders.standaloneSetup(
              new SecondLookController(
                  looks,
                  new SecondLookSettings(true, Duration.ofSeconds(10), Duration.ofHours(24)),
                  AiLedSettings.defaults(),
                  Clock.systemUTC()))
          .build();

  @Test
  void showsSkippedTradesInPointsAfterCosts() throws Exception {
    when(looks.findSince(any()))
        .thenReturn(
            List.of(
                new SecondLook(
                    5L,
                    9,
                    "XAUTUSD",
                    Direction.LONG,
                    Instant.EPOCH,
                    new BigDecimal("3600.5"),
                    new BigDecimal("3594.5"),
                    new BigDecimal("3610"),
                    SecondLookVerdict.SKIP,
                    "Support broke.",
                    3460,
                    null,
                    "v",
                    null,
                    0,
                    0,
                    BigDecimal.ZERO,
                    SecondLookOutcome.STOP,
                    new BigDecimal("-6"),
                    Instant.EPOCH)));

    mvc.perform(get("/api/v1/insights/second-looks"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.enabled").value(true))
        .andExpect(jsonPath("$.days").value(30))
        .andExpect(jsonPath("$.markets[0].skipped.lost").value(1))
        .andExpect(jsonPath("$.markets[0].skipped.points").value("-9.0"))
        .andExpect(jsonPath("$.markets[0].averageWaitSeconds").value("3.5"))
        .andExpect(jsonPath("$.skipped[0].entry").value("3600.5"))
        .andExpect(jsonPath("$.skipped[0].points").value("-9.0"));
  }

  @Test
  void refusesABadPeriod() throws Exception {
    mvc.perform(get("/api/v1/insights/second-looks?days=0")).andExpect(status().isBadRequest());
  }
}
