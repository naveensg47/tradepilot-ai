package ai.tradepilot.api.insights;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ai.tradepilot.common.domain.Instrument;
import ai.tradepilot.marketdata.InstrumentCatalog;
import ai.tradepilot.signal.pipeline.MarketClosure;
import ai.tradepilot.signal.pipeline.MarketHours;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/** Web-layer test of {@link MarketClosureController}: only closed markets are listed. */
class MarketClosureControllerTest {

  private static final Instant NOW = Instant.parse("2026-12-25T18:00:00Z");

  @Test
  void listsOnlyTheClosedMarkets() throws Exception {
    InstrumentCatalog catalog = mock(InstrumentCatalog.class);
    MarketHours hours = mock(MarketHours.class);
    Instrument btc = instrument("BTCUSD");
    Instrument gold = instrument("XAUTUSD");
    when(catalog.all()).thenReturn(List.of(btc, gold));
    when(hours.closure("BTCUSD", NOW)).thenReturn(Optional.empty());
    when(hours.closure("XAUTUSD", NOW))
        .thenReturn(
            Optional.of(
                new MarketClosure(
                    "XAUTUSD", "closed", "Christmas Day", Instant.parse("2026-12-27T23:00:00Z"))));
    var mvc =
        MockMvcBuilders.standaloneSetup(
                new MarketClosureController(catalog, hours, Clock.fixed(NOW, ZoneOffset.UTC)))
            .build();

    mvc.perform(get("/api/v1/insights/closures"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.length()").value(1))
        .andExpect(jsonPath("$[0].symbol").value("XAUTUSD"))
        .andExpect(jsonPath("$[0].holiday").value("Christmas Day"))
        .andExpect(jsonPath("$[0].reopensAt").value("2026-12-27T23:00:00Z"));
  }

  private static Instrument instrument(String symbol) {
    Instrument i = mock(Instrument.class);
    when(i.symbol()).thenReturn(symbol);
    return i;
  }
}
