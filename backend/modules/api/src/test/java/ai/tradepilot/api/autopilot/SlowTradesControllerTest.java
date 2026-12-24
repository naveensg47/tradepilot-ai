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
import ai.tradepilot.tracker.slow.SlowTrade;
import ai.tradepilot.tracker.slow.SlowTradeCheckpoint;
import ai.tradepilot.tracker.slow.SlowTradeStatus;
import ai.tradepilot.tracker.slow.SlowTrades;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/** Web-layer tests of {@link SlowTradesController}. */
class SlowTradesControllerTest {

  private static final String URL = "/api/v1/autopilot/slow-trades";
  private static final Instant AT = Instant.parse("2026-12-24T12:00:00Z");

  private final SlowTrades slowTrades = mock(SlowTrades.class);
  private final MockMvc mvc =
      MockMvcBuilders.standaloneSetup(new SlowTradesController(slowTrades)).build();

  @Test
  void showsOpenTradesWithTheNewestPriceAndTheRecord() throws Exception {
    when(slowTrades.enabled()).thenReturn(true);
    when(slowTrades.checkpoints())
        .thenReturn(List.of(new SlowTradeCheckpoint("XAUTUSD", AT, new BigDecimal("3590"))));
    when(slowTrades.trades())
        .thenReturn(
            List.of(
                trade(3, SlowTradeStatus.OPEN, null, null),
                trade(2, SlowTradeStatus.TARGET, "3700", "0.49"),
                trade(1, SlowTradeStatus.STOPPED, "3400", "-1.01")));

    mvc.perform(get(URL))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.enabled").value(true))
        .andExpect(jsonPath("$.closed").value(2))
        .andExpect(jsonPath("$.won").value(1))
        .andExpect(jsonPath("$.totalR").value(-0.52))
        .andExpect(jsonPath("$.trades[0].status").value("OPEN"))
        .andExpect(jsonPath("$.trades[0].lastPrice").value(3590))
        .andExpect(jsonPath("$.trades[0].checkedAt").value("2026-12-24T13:00:00Z"))
        .andExpect(jsonPath("$.trades[1].resultPoints").value(98))
        .andExpect(jsonPath("$.trades[1].lastPrice").isEmpty());
  }

  @Test
  void switchesOffAndRefusesAnEmptyChange() throws Exception {
    mvc.perform(put(URL).contentType(MediaType.APPLICATION_JSON).content("{}"))
        .andExpect(status().isBadRequest());
    verify(slowTrades, never()).switchTo(anyBoolean());

    mvc.perform(put(URL).contentType(MediaType.APPLICATION_JSON).content("{\"enabled\":false}"))
        .andExpect(status().isOk());
    verify(slowTrades).switchTo(false);
  }

  /** A gold buy at 3600 with 2 points of costs once it ended. */
  private static SlowTrade trade(long id, SlowTradeStatus status, String exit, String result) {
    return new SlowTrade(
        id,
        "XAUTUSD",
        Direction.LONG,
        AT.minusSeconds(3600 * id),
        new BigDecimal("3600"),
        new BigDecimal("3400"),
        new BigDecimal("3700"),
        new BigDecimal("66.67"),
        status,
        exit == null ? null : AT,
        exit == null ? null : new BigDecimal(exit),
        exit == null ? null : new BigDecimal("2"),
        result == null ? null : new BigDecimal(result));
  }
}
