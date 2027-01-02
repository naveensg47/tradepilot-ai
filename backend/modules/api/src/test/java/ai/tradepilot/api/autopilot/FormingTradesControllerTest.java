package ai.tradepilot.api.autopilot;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.common.domain.TradingStyle;
import ai.tradepilot.signal.forming.FormingTrade;
import ai.tradepilot.signal.forming.FormingTrades;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/** Web-layer test of {@link FormingTradesController}: the names the screen relies on. */
class FormingTradesControllerTest {

  @Test
  void sendsTheStartStopAndTarget() throws Exception {
    Instant now = Instant.parse("2027-01-04T10:20:00Z");
    FormingTrades forming = mock(FormingTrades.class);
    when(forming.now())
        .thenReturn(
            new FormingTrades.View(
                now,
                3,
                List.of(
                    new FormingTrade(
                        "BTCUSD",
                        "5-day breakout",
                        null,
                        TradingStyle.SWING,
                        "1h",
                        now.plusSeconds(2400),
                        Direction.SHORT,
                        new BigDecimal("47000"),
                        new BigDecimal("46500"),
                        new BigDecimal("47500"),
                        new BigDecimal("44500"),
                        false))));

    MockMvcBuilders.standaloneSetup(new FormingTradesController(forming))
        .build()
        .perform(get("/api/v1/autopilot/forming"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.watched").value(3))
        .andExpect(jsonPath("$.trades[0].name").value("5-day breakout"))
        .andExpect(jsonPath("$.trades[0].timeframe").value("1h"))
        .andExpect(jsonPath("$.trades[0].direction").value("SHORT"))
        .andExpect(jsonPath("$.trades[0].start").value(46500))
        .andExpect(jsonPath("$.trades[0].stop").value(47500))
        .andExpect(jsonPath("$.trades[0].target").value(44500))
        .andExpect(jsonPath("$.trades[0].practice").value(false));
  }
}
