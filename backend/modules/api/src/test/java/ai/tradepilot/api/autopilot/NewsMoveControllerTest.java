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

import ai.tradepilot.context.impact.NewsKind;
import ai.tradepilot.signal.newsmove.NewsMoveRepository.Reading;
import ai.tradepilot.signal.newsmove.NewsMoveRepository.Results;
import ai.tradepilot.signal.newsmove.NewsMoveTrader;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/** Web-layer tests of {@link NewsMoveController}. */
class NewsMoveControllerTest {

  private static final String URL = "/api/v1/autopilot/news-move";

  private final NewsMoveTrader trader = mock(NewsMoveTrader.class);
  private final MockMvc mvc =
      MockMvcBuilders.standaloneSetup(new NewsMoveController(trader)).build();

  @BeforeEach
  void setUp() {
    when(trader.state())
        .thenReturn(
            new NewsMoveTrader.State(
                true,
                false,
                new Results(4, 3, new BigDecimal("1.25"), new BigDecimal("0.8")),
                new BigDecimal("3"),
                10,
                List.of(
                    new Reading(
                        Instant.parse("2027-01-13T13:30:00Z"),
                        NewsKind.CPI,
                        new BigDecimal("4000"),
                        new BigDecimal("4008"),
                        new BigDecimal("0.2"),
                        true,
                        "A buy was passed on."))));
  }

  @Test
  void showsTheSwitchTheResultsAndTheReleases() throws Exception {
    mvc.perform(get(URL))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.enabled").value(true))
        .andExpect(jsonPath("$.parkedItself").value(false))
        .andExpect(jsonPath("$.closed").value(4))
        .andExpect(jsonPath("$.won").value(3))
        .andExpect(jsonPath("$.money").value(1.25))
        .andExpect(jsonPath("$.resultR").value(0.8))
        .andExpect(jsonPath("$.parkAtR").value(3))
        .andExpect(jsonPath("$.reviewAfter").value(10))
        .andExpect(jsonPath("$.readings[0].label").value("US inflation (CPI)"))
        .andExpect(jsonPath("$.readings[0].movePct").value(0.2))
        .andExpect(jsonPath("$.readings[0].note").value("A buy was passed on."));
  }

  @Test
  void parksItAndRefusesAnEmptyChange() throws Exception {
    mvc.perform(put(URL).contentType(MediaType.APPLICATION_JSON).content("{}"))
        .andExpect(status().isBadRequest());
    verify(trader, never()).switchTo(anyBoolean());

    mvc.perform(put(URL).contentType(MediaType.APPLICATION_JSON).content("{\"enabled\":false}"))
        .andExpect(status().isOk());
    verify(trader).switchTo(false);
  }
}
