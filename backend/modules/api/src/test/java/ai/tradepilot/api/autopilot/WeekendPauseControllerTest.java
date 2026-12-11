package ai.tradepilot.api.autopilot;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ai.tradepilot.signal.pipeline.WeekendPause;
import ai.tradepilot.signal.pipeline.WeekendPauseSettings;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/** Web-layer tests of {@link WeekendPauseController} with a mocked switch. */
class WeekendPauseControllerTest {

  private final WeekendPause pause = mock(WeekendPause.class);
  private final MockMvc mvc =
      MockMvcBuilders.standaloneSetup(new WeekendPauseController(pause)).build();

  @BeforeEach
  void setUp() {
    when(pause.window()).thenReturn(new WeekendPauseSettings(true, null).window());
  }

  @Test
  void showsTheSwitchWithItsWindow() throws Exception {
    when(pause.isOn()).thenReturn(true);

    mvc.perform(get("/api/v1/autopilot/weekend-pause"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.enabled").value(true))
        .andExpect(jsonPath("$.window").value("Friday 17:00 to Sunday 18:00 (America/New_York)"));
  }

  @Test
  void switchesItOffAndRejectsAnEmptyBody() throws Exception {
    when(pause.set(false)).thenReturn(false);

    mvc.perform(
            put("/api/v1/autopilot/weekend-pause")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"enabled\":false}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.enabled").value(false));
    mvc.perform(
            put("/api/v1/autopilot/weekend-pause")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}"))
        .andExpect(status().isBadRequest());
  }
}
