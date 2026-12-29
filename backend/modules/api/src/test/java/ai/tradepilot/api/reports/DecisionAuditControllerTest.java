package ai.tradepilot.api.reports;

import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import ai.tradepilot.backtest.forward.DecisionAudit;
import ai.tradepilot.backtest.forward.ForwardSettings;
import ai.tradepilot.common.exchange.ExchangeVenue;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

class DecisionAuditControllerTest {
  private static final ForwardSettings SETTINGS =
      new ForwardSettings(true, List.of("XAUTUSD", "BTCUSD", "ETHUSD"));

  @Test
  void acceptsOnlyConfiguredInstrumentsWithACostProfile() throws Exception {
    var service = mock(DecisionAudit.class);
    var mvc =
        MockMvcBuilders.standaloneSetup(
                new DecisionAuditController(service, new ForwardSettings(true, List.of("XAUTUSD"))))
            .build();
    var user = UUID.randomUUID();
    mvc.perform(
            get("/api/v1/reports/decision-audit?venue=TESTNET&symbol=BTCUSD")
                .principal(user::toString))
        .andExpect(status().isBadRequest());
    var all =
        MockMvcBuilders.standaloneSetup(new DecisionAuditController(service, SETTINGS)).build();
    mvc.perform(
            get("/api/v1/reports/decision-audit?venue=TESTNET&symbol=ETHUSD")
                .principal(user::toString))
        .andExpect(status().isBadRequest());
    all.perform(
            get("/api/v1/reports/decision-audit?venue=TESTNET&symbol=ETHUSD")
                .principal(user::toString))
        .andExpect(status().isBadRequest());
    verifyNoInteractions(service);
  }

  @Test
  void scopedReadOnlyContract() throws Exception {
    var service = mock(DecisionAudit.class);
    var mvc =
        MockMvcBuilders.standaloneSetup(new DecisionAuditController(service, SETTINGS)).build();
    var user = UUID.randomUUID();
    mvc.perform(get("/api/v1/reports/decision-audit/markets").principal(user::toString))
        .andExpect(status().isOk())
        .andExpect(content().json("[\"XAUTUSD\",\"BTCUSD\"]"));
    String url = "/api/v1/reports/decision-audit?venue=TESTNET&symbol=XAUTUSD";
    mvc.perform(get(url)).andExpect(status().isUnauthorized());
    mvc.perform(get(url + "&days=500").principal(user::toString))
        .andExpect(status().isBadRequest());
    verifyNoInteractions(service);
    when(service.report(user, "XAUTUSD", 7, ExchangeVenue.TESTNET))
        .thenReturn(
            new DecisionAudit.Report(
                "XAUTUSD", 300, 600, List.of(), List.of(), List.of(), 0, 0, 0));
    mvc.perform(get(url + "&user=" + UUID.randomUUID()).principal(user::toString))
        .andExpect(status().isOk())
        .andExpect(header().string("Cache-Control", "no-store"))
        .andExpect(jsonPath("$.slots").isArray())
        .andExpect(jsonPath("$.trials").isArray())
        .andExpect(jsonPath("$.fills").isArray());
    verify(service).report(user, "XAUTUSD", 7, ExchangeVenue.TESTNET);
  }
}
