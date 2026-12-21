package ai.tradepilot.api.reports;

import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import ai.tradepilot.backtest.forward.ForwardReport;
import ai.tradepilot.backtest.forward.ForwardReports;
import ai.tradepilot.backtest.forward.ForwardSettings;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

class ForwardControllerTest {
  private static final ForwardSettings SETTINGS =
      new ForwardSettings(true, List.of("XAUTUSD", "BTCUSD", "ETHUSD"));

  @Test
  void acceptsOnlyConfiguredInstrumentsWithACostProfile() throws Exception {
    var service = mock(ForwardReports.class);
    var mvc =
        MockMvcBuilders.standaloneSetup(
                new ForwardController(service, new ForwardSettings(true, List.of("XAUTUSD"))))
            .build();
    var user = UUID.randomUUID();
    mvc.perform(get("/api/v1/reports/forward?symbol=BTCUSD").principal(user::toString))
        .andExpect(status().isBadRequest());
    var all = MockMvcBuilders.standaloneSetup(new ForwardController(service, SETTINGS)).build();
    mvc.perform(get("/api/v1/reports/forward?symbol=ETHUSD").principal(user::toString))
        .andExpect(status().isBadRequest());
    all.perform(get("/api/v1/reports/forward?symbol=ETHUSD").principal(user::toString))
        .andExpect(status().isBadRequest());
    verifyNoInteractions(service);
  }

  @Test
  void scopedReadOnlyContract() throws Exception {
    var service = mock(ForwardReports.class);
    var mvc = MockMvcBuilders.standaloneSetup(new ForwardController(service, SETTINGS)).build();
    var user = UUID.randomUUID();
    String url = "/api/v1/reports/forward?symbol=XAUTUSD";
    mvc.perform(get(url)).andExpect(status().isUnauthorized());
    mvc.perform(get(url + "&days=500").principal(user::toString))
        .andExpect(status().isBadRequest());
    verifyNoInteractions(service);
    when(service.report(user, "XAUTUSD", 7))
        .thenReturn(
            new ForwardReport(
                "XAUTUSD",
                7,
                1,
                100,
                30,
                List.of(),
                List.of(),
                new ForwardReport.Account(1, 0, 0, 0, 0, null, null, null, 0, 0),
                new ForwardReport.Health(null, null, null, 0, 0, 0, 0, 0, 0),
                List.of(),
                new ai.tradepilot.backtest.forward.RollingReview(1, 2, 3, 1, 0, 0, List.of()),
                List.of(),
                null,
                null));
    mvc.perform(get(url + "&user=" + UUID.randomUUID()).principal(user::toString))
        .andExpect(status().isOk())
        .andExpect(header().string("Cache-Control", "no-store"))
        .andExpect(jsonPath("$.rolling.expected").value(1))
        .andExpect(jsonPath("$.timing").isArray())
        .andExpect(jsonPath("$.health.overdue").value(0))
        .andExpect(jsonPath("$.account.accepted").value(1));
    verify(service).report(user, "XAUTUSD", 7);
  }
}
