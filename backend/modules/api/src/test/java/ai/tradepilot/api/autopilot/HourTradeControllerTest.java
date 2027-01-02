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

import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.signal.hours.HourPractice.Day;
import ai.tradepilot.signal.hours.HourRule;
import ai.tradepilot.signal.hours.HourTradeRepository.Results;
import ai.tradepilot.signal.hours.HourTrader;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/** Web-layer tests of {@link HourTradeController}. */
class HourTradeControllerTest {

  private static final String URL = "/api/v1/autopilot/hour-trades";

  private final HourTrader trader = mock(HourTrader.class);
  private final MockMvc mvc =
      MockMvcBuilders.standaloneSetup(new HourTradeController(trader)).build();

  @BeforeEach
  void setUp() {
    LocalDate day = LocalDate.of(2027, 1, 5);
    when(trader.state())
        .thenReturn(
            new HourTrader.State(
                true,
                false,
                new Results(2, 1, new BigDecimal("0.4"), new BigDecimal("0.1")),
                "A sell was passed on.",
                new BigDecimal("3"),
                30,
                LocalDate.of(2027, 1, 4),
                List.of(
                    new HourTrader.RuleState(
                        HourRule.GOLD_NIGHT_RETURN,
                        true,
                        Instant.parse("2027-01-06T22:55:00Z"),
                        2,
                        1,
                        0.07,
                        List.of(new Day(day, 0.11, Direction.SHORT, 0.09))))));
  }

  @Test
  void showsTheSwitchTheResultsAndThePractice() throws Exception {
    mvc.perform(get(URL))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.enabled").value(true))
        .andExpect(jsonPath("$.closed").value(2))
        .andExpect(jsonPath("$.note").value("A sell was passed on."))
        .andExpect(jsonPath("$.rules[0].rule").value("GOLD_NIGHT_RETURN"))
        .andExpect(jsonPath("$.rules[0].symbol").value("XAUTUSD"))
        .andExpect(jsonPath("$.rules[0].ordersToo").value(true))
        .andExpect(jsonPath("$.rules[0].latest[0].direction").value("SHORT"))
        .andExpect(jsonPath("$.rules[0].latest[0].resultPct").value(0.09));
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
