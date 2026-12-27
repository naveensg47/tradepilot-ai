package ai.tradepilot.api.research;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ai.tradepilot.common.domain.TradingStyle;
import ai.tradepilot.common.exchange.ExchangeVenue;
import ai.tradepilot.signal.basis.StrategyRecord;
import ai.tradepilot.signal.basis.StrategyRecordReader;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/** Web-layer tests of {@link StrategyRecordsController}. */
class StrategyRecordsControllerTest {

  private static final String URL = "/api/v1/strategy-records";

  private final StrategyRecordReader records = mock(StrategyRecordReader.class);
  private final MockMvc mvc =
      MockMvcBuilders.standaloneSetup(
              new StrategyRecordsController(records, () -> ExchangeVenue.TESTNET))
          .build();

  @Test
  void listsTheSignedInAccountsRecords() throws Exception {
    UUID user = UUID.randomUUID();
    when(records.all(user, ExchangeVenue.TESTNET))
        .thenReturn(
            List.of(
                new StrategyRecord(
                    "Break and retest",
                    StrategyRecord.Source.AI,
                    "XAUTUSD",
                    TradingStyle.INTRADAY,
                    7,
                    5,
                    new BigDecimal("6.40"))));

    mvc.perform(get(URL).principal(user::toString))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].name").value("Break and retest"))
        .andExpect(jsonPath("$[0].source").value("AI"))
        .andExpect(jsonPath("$[0].style").value("INTRADAY"))
        .andExpect(jsonPath("$[0].trades").value(7))
        .andExpect(jsonPath("$[0].wins").value(5))
        .andExpect(jsonPath("$[0].pnl").value(6.4));
  }

  /** ADR-0153: the account in use unless another is asked for; never both added together. */
  @Test
  void showsTheAccountAskedFor() throws Exception {
    UUID user = UUID.randomUUID();

    mvc.perform(get(URL + "?venue=LIVE").principal(user::toString)).andExpect(status().isOk());

    verify(records).all(user, ExchangeVenue.LIVE);
    verifyNoMoreInteractions(records);
    mvc.perform(get(URL + "?venue=BOTH").principal(user::toString))
        .andExpect(status().isBadRequest());
  }

  @Test
  void refusesAnUnknownAccount() throws Exception {
    mvc.perform(get(URL).principal(() -> "nobody")).andExpect(status().isUnauthorized());
  }
}
