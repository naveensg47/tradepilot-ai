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

import ai.tradepilot.signal.multiday.MultiDayBreakouts;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/** Web-layer tests of {@link MultiDayController}. */
class MultiDayControllerTest {

  private static final String URL = "/api/v1/autopilot/multi-day";

  private final MultiDayBreakouts breakouts = mock(MultiDayBreakouts.class);
  private final MockMvc mvc =
      MockMvcBuilders.standaloneSetup(new MultiDayController(breakouts)).build();

  @Test
  void showsWhatEachMarketWaitsFor() throws Exception {
    when(breakouts.enabled()).thenReturn(true);
    when(breakouts.maxOpen()).thenReturn(1);
    when(breakouts.markets())
        .thenReturn(
            List.of(
                new MultiDayBreakouts.Market(
                    "XAUTUSD", new BigDecimal("3650"), new BigDecimal("3540"), true, "Inside.")));

    mvc.perform(get(URL))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.enabled").value(true))
        .andExpect(jsonPath("$.maxOpen").value(1))
        .andExpect(jsonPath("$.markets[0].symbol").value("XAUTUSD"))
        .andExpect(jsonPath("$.markets[0].buyAbove").value(3650))
        .andExpect(jsonPath("$.markets[0].sellBelow").value(3540))
        .andExpect(jsonPath("$.markets[0].startsInPauses").value(true))
        .andExpect(jsonPath("$.markets[0].note").value("Inside."));
  }

  @Test
  void switchesOffAndRefusesAnEmptyChange() throws Exception {
    mvc.perform(put(URL).contentType(MediaType.APPLICATION_JSON).content("{}"))
        .andExpect(status().isBadRequest());
    verify(breakouts, never()).switchTo(anyBoolean());

    mvc.perform(put(URL).contentType(MediaType.APPLICATION_JSON).content("{\"enabled\":false}"))
        .andExpect(status().isOk());
    verify(breakouts).switchTo(false);
  }
}
