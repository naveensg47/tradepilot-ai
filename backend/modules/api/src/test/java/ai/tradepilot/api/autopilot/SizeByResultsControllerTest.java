package ai.tradepilot.api.autopilot;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ai.tradepilot.common.domain.Instrument;
import ai.tradepilot.marketdata.InstrumentCatalog;
import ai.tradepilot.risk.discipline.TradeLedger;
import ai.tradepilot.risk.results.ResultsSizeSettings;
import ai.tradepilot.risk.results.ResultsSizer;
import ai.tradepilot.risk.results.TradeResult;
import java.math.BigDecimal;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/** Web-layer test of {@link SizeByResultsController}. */
class SizeByResultsControllerTest {

  @Test
  void saysWhichMarketsTradeSmallerAndWhy() throws Exception {
    Instrument bitcoin = mock(Instrument.class);
    when(bitcoin.symbol()).thenReturn("BTCUSD");
    InstrumentCatalog instruments = mock(InstrumentCatalog.class);
    when(instruments.all()).thenReturn(List.of(bitcoin));
    TradeLedger ledger = mock(TradeLedger.class);
    when(ledger.recentResults(any(), eq("BTCUSD"), anyInt()))
        .thenReturn(Collections.nCopies(9, new TradeResult(null, new BigDecimal("-0.5"))));

    MockMvcBuilders.standaloneSetup(
            new SizeByResultsController(
                instruments, new ResultsSizer(ledger, ResultsSizeSettings.defaults())))
        .build()
        .perform(
            get("/api/v1/autopilot/size-by-results").principal(() -> UUID.randomUUID().toString()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.enabled").value(true))
        .andExpect(jsonPath("$.rows.length()").value(3))
        .andExpect(jsonPath("$.rows[0].symbol").value("BTCUSD"))
        .andExpect(jsonPath("$.rows[0].style").value("SCALP"))
        .andExpect(jsonPath("$.rows[0].share").value(0.5))
        .andExpect(jsonPath("$.rows[0].basis").value("MARKET"))
        .andExpect(jsonPath("$.rows[0].trades").value(9))
        .andExpect(jsonPath("$.rows[0].winners").value(0));
  }
}
