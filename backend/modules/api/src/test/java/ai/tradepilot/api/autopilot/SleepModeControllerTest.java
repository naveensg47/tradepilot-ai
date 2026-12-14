package ai.tradepilot.api.autopilot;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ai.tradepilot.risk.sleep.SleepMode;
import ai.tradepilot.risk.sleep.SleepProperties;
import ai.tradepilot.risk.sleep.SleepSettings;
import ai.tradepilot.risk.sleep.SleepStatus;
import java.security.Principal;
import java.time.Instant;
import java.time.LocalTime;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/** Web-layer tests of {@link SleepModeController} with a mocked sleep mode. */
class SleepModeControllerTest {

  private static final UUID USER = UUID.randomUUID();
  private static final Principal ME = USER::toString;
  private static final SleepSettings NIGHT =
      new SleepSettings(true, LocalTime.of(23, 30), LocalTime.of(7, 0), null, null);

  private final SleepMode sleep = mock(SleepMode.class);
  private final MockMvc mvc =
      MockMvcBuilders.standaloneSetup(new SleepModeController(sleep, SleepProperties.defaults()))
          .build();

  @Test
  void showsWhetherAsleepAndWhatChanges() throws Exception {
    when(sleep.status(USER))
        .thenReturn(new SleepStatus(true, Instant.parse("2026-12-15T01:30:00Z"), NIGHT, null));

    mvc.perform(get("/api/v1/sleep-mode").principal(ME))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.asleep").value(true))
        .andExpect(jsonPath("$.until").exists())
        .andExpect(jsonPath("$.zone").value("Asia/Kolkata"))
        .andExpect(jsonPath("$.whileAsleep.length()").value(5));
  }

  @Test
  void setsTheScheduleAndRejectsTheSameStartAndEnd() throws Exception {
    when(sleep.setSchedule(USER, true, LocalTime.of(23, 30), LocalTime.of(7, 0)))
        .thenReturn(SleepStatus.awake(NIGHT, null));

    mvc.perform(
            put("/api/v1/sleep-mode/schedule")
                .principal(ME)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"enabled\":true,\"start\":\"23:30\",\"end\":\"07:00\"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.scheduleEnabled").value(true));
    mvc.perform(
            put("/api/v1/sleep-mode/schedule")
                .principal(ME)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"enabled\":true,\"start\":\"07:00\",\"end\":\"07:00\"}"))
        .andExpect(status().isBadRequest());
  }

  @Test
  void aPastAwayTimeIsABadRequest() throws Exception {
    when(sleep.awayUntil(eq(USER), any()))
        .thenThrow(new IllegalArgumentException("Pick a time in the future."));

    mvc.perform(
            put("/api/v1/sleep-mode/away")
                .principal(ME)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"until\":\"2020-01-01T00:00:00Z\"}"))
        .andExpect(status().isBadRequest());
  }
}
