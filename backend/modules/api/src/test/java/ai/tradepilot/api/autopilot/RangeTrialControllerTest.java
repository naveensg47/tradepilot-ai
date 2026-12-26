package ai.tradepilot.api.autopilot;

import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ai.tradepilot.signal.rangetrial.RangeTrial;
import ai.tradepilot.signal.rangetrial.RangeTrialRepository.Results;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/** Web-layer tests of {@link RangeTrialController}. */
class RangeTrialControllerTest {

  private static final String URL = "/api/v1/autopilot/range-trial";

  private final RangeTrial trial = mock(RangeTrial.class);
  private final MockMvc mvc =
      MockMvcBuilders.standaloneSetup(new RangeTrialController(trial)).build();

  @BeforeEach
  void setUp() {
    when(trial.state())
        .thenReturn(
            new RangeTrial.State(
                true,
                false,
                new Results(4, 3, new BigDecimal("1.25"), new BigDecimal("0.8")),
                1,
                new BigDecimal("3"),
                10,
                List.of(new RangeTrial.Market("XAUTUSD", "Not sideways right now."))));
  }

  @Test
  void showsTheSwitchTheResultsAndTheMarkets() throws Exception {
    mvc.perform(get(URL))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.enabled").value(true))
        .andExpect(jsonPath("$.parkedItself").value(false))
        .andExpect(jsonPath("$.closed").value(4))
        .andExpect(jsonPath("$.won").value(3))
        .andExpect(jsonPath("$.money").value(1.25))
        .andExpect(jsonPath("$.resultR").value(0.8))
        .andExpect(jsonPath("$.open").value(1))
        .andExpect(jsonPath("$.parkAtR").value(3))
        .andExpect(jsonPath("$.reviewAfter").value(10))
        .andExpect(jsonPath("$.markets[0].symbol").value("XAUTUSD"))
        .andExpect(jsonPath("$.markets[0].note").value("Not sideways right now."));
  }

  @Test
  void parksItAndRefusesAnEmptyChange() throws Exception {
    mvc.perform(put(URL).contentType(MediaType.APPLICATION_JSON).content("{}"))
        .andExpect(status().isBadRequest());
    verify(trial, never()).switchTo(anyBoolean());

    mvc.perform(put(URL).contentType(MediaType.APPLICATION_JSON).content("{\"enabled\":false}"))
        .andExpect(status().isOk());
    verify(trial).switchTo(false);
  }
}
