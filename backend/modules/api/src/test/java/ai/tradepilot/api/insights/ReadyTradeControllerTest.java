package ai.tradepilot.api.insights;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ai.tradepilot.analysis.judge.ReadyTrade;
import ai.tradepilot.analysis.judge.SetupType;
import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.signal.ailed.ArmedTrade;
import ai.tradepilot.signal.ailed.ReadyTradeBook;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/** Web-layer tests of {@link ReadyTradeController} with a mocked book. */
class ReadyTradeControllerTest {

  private final ReadyTradeBook book = mock(ReadyTradeBook.class);
  private final MockMvc mvc =
      MockMvcBuilders.standaloneSetup(new ReadyTradeController(book)).build();

  @Test
  void listsTheWaitingTradesOfOneInstrument() throws Exception {
    Instant at = Instant.parse("2026-12-11T14:15:00Z");
    when(book.waiting("XAUTUSD"))
        .thenReturn(
            List.of(
                new ArmedTrade(
                    3L,
                    "XAUTUSD",
                    41,
                    new ReadyTrade(
                        Direction.SHORT,
                        SetupType.LIQUIDITY_SWEEP,
                        4,
                        4035,
                        4041,
                        4027,
                        4020,
                        0,
                        45,
                        "Sell a rejection at yesterday's high."),
                    4,
                    6.5,
                    4030,
                    at,
                    at.plusSeconds(2700))));

    mvc.perform(get("/api/v1/insights/ready-trades?symbol=xautusd"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].id").value(3))
        .andExpect(jsonPath("$[0].direction").value("SHORT"))
        .andExpect(jsonPath("$[0].triggerPrice").value("4035"))
        .andExpect(jsonPath("$[0].target3").value("0"))
        .andExpect(jsonPath("$[0].sourceDecisionId").value(41));
  }
}
