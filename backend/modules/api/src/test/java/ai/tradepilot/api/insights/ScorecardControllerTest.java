package ai.tradepilot.api.insights;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ai.tradepilot.common.domain.TimeRange;
import ai.tradepilot.signal.scorecard.ScoreLine;
import ai.tradepilot.signal.scorecard.Scorecard;
import ai.tradepilot.signal.scorecard.ScorecardService;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/** Web-layer tests of {@link ScorecardController} with a mocked service. */
class ScorecardControllerTest {

  private final ScorecardService service = mock(ScorecardService.class);
  private final MockMvc mvc =
      MockMvcBuilders.standaloneSetup(new ScorecardController(service)).build();

  private static final Instant FROM = Instant.parse("2026-12-20T18:30:00Z");
  private static final Instant TO = Instant.parse("2026-12-21T18:30:00Z");

  @Test
  void anExactRangeWinsOverDays() throws Exception {
    when(service.between(new TimeRange(FROM, TO)))
        .thenReturn(
            new Scorecard(FROM, List.of(ScoreLine.of(ScorecardService.ALL, List.of())), List.of()));

    mvc.perform(
            get(
                "/api/v1/insights/scorecard?days=7&from=2026-12-20T18:30:00Z&to=2026-12-21T18:30:00Z"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.since").value("2026-12-20T18:30:00Z"));
  }

  @Test
  void returnsTheTotalsForTheAskedDays() throws Exception {
    when(service.lastDays(3))
        .thenReturn(
            new Scorecard(
                Instant.parse("2026-12-08T12:00:00Z"),
                List.of(ScoreLine.of(ScorecardService.ALL, List.of())),
                List.of()));

    mvc.perform(get("/api/v1/insights/scorecard?days=3"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.lines[0].symbol").value("ALL"))
        .andExpect(jsonPath("$.lines[0].calls").value(0))
        .andExpect(jsonPath("$.predictions").isEmpty());
  }

  @Test
  void rejectsAnOddPeriod() throws Exception {
    when(service.lastDays(0)).thenThrow(new IllegalArgumentException("days must be 1-90"));

    mvc.perform(get("/api/v1/insights/scorecard?days=0")).andExpect(status().isBadRequest());
  }
}
