package ai.tradepilot.api.alerts;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ai.tradepilot.notification.AlertService;
import ai.tradepilot.notification.AlertType;
import ai.tradepilot.notification.DeliveryHealth;
import ai.tradepilot.notification.command.CommandAccount;
import ai.tradepilot.notification.command.CommandSettings;
import java.security.Principal;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/**
 * R13: only the account whose phone gets the alerts may change them or send a test; any account
 * sees whether Telegram is set up, never the token or chat id.
 */
class AlertSettingsControllerTest {

  private static final UUID OWNER = UUID.randomUUID();
  private static final Principal ME = OWNER::toString;
  private static final Principal OTHER = () -> UUID.randomUUID().toString();

  private final AlertService alerts = mock(AlertService.class);
  private final CommandAccount account = mock(CommandAccount.class);
  private final MockMvc mvc =
      MockMvcBuilders.standaloneSetup(
              new AlertSettingsController(
                  alerts,
                  account,
                  new CommandSettings(
                      true, Duration.ofSeconds(25), Duration.ofSeconds(60), Duration.ofMinutes(2))))
          .build();

  @BeforeEach
  void setUp() {
    when(alerts.status()).thenReturn(new AlertService.Status(true, true));
    when(alerts.credentials()).thenReturn(new AlertService.Credentials(true, true));
    when(alerts.switches()).thenReturn(Map.of(AlertType.TRADE_OPENED, true));
    when(alerts.update(any())).thenReturn(Map.of(AlertType.TRADE_OPENED, false));
    when(account.resolve()).thenReturn(Optional.of(OWNER));
  }

  @Test
  void theAlertAccountMayChangeAndTest() throws Exception {
    mvc.perform(get("/api/v1/alerts/settings").principal(ME))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.canChange").value(true))
        .andExpect(jsonPath("$.setup.botTokenSet").value(true))
        .andExpect(jsonPath("$.setup.chatIdSet").value(true))
        .andExpect(jsonPath("$.setup.commandsOn").value(true));
    mvc.perform(
            put("/api/v1/alerts/settings")
                .principal(ME)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"values\":{\"tradeOpened\":false}}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.alerts[0].enabled").value(false));
    mvc.perform(post("/api/v1/alerts/test").principal(ME)).andExpect(status().isOk());
    verify(alerts).sendTest();
  }

  /** U15: delivery health goes to the alert account only, as counts, times and a failure kind. */
  @Test
  void deliveryHealthIsForTheAlertAccountOnly() throws Exception {
    Instant at = Instant.parse("2026-12-21T10:00:00Z");
    when(alerts.delivery())
        .thenReturn(
            new DeliveryHealth.Snapshot(at, 3, 1, 1, at, at, DeliveryHealth.Failure.REFUSED, at));

    mvc.perform(get("/api/v1/alerts/delivery").principal(ME))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.ready").value(true))
        .andExpect(jsonPath("$.sent").value(3))
        .andExpect(jsonPath("$.chartFallbacks").value(1))
        .andExpect(jsonPath("$.lastFailure").value("REFUSED"));
    mvc.perform(get("/api/v1/alerts/delivery").principal(OTHER)).andExpect(status().isForbidden());
  }

  @Test
  void anotherAccountSeesTheSetUpButCannotChangeOrTest() throws Exception {
    mvc.perform(get("/api/v1/alerts/settings").principal(OTHER))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.canChange").value(false))
        .andExpect(jsonPath("$.setup.botTokenSet").value(true));
    mvc.perform(
            put("/api/v1/alerts/settings")
                .principal(OTHER)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"values\":{\"tradeOpened\":false}}"))
        .andExpect(status().isForbidden());
    mvc.perform(post("/api/v1/alerts/test").principal(OTHER)).andExpect(status().isForbidden());
    verify(alerts, never()).update(any());
    verify(alerts, never()).sendTest();
  }

  @Test
  void withNoClearAlertAccountNobodyCanChangeThem() throws Exception {
    when(account.resolve()).thenReturn(Optional.empty());
    mvc.perform(post("/api/v1/alerts/test").principal(ME)).andExpect(status().isForbidden());
    verify(alerts, never()).sendTest();
  }
}
