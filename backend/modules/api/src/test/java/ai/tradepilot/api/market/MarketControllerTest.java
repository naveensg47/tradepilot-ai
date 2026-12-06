package ai.tradepilot.api.market;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ai.tradepilot.common.domain.Ticker;
import ai.tradepilot.common.exchange.StreamState;
import ai.tradepilot.marketdata.live.LivePrice;
import ai.tradepilot.marketdata.live.LivePriceService;
import ai.tradepilot.marketdata.live.PriceFeedStatus;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/** Web-layer tests of {@link MarketController} with a mocked service (no Spring context). */
class MarketControllerTest {

  private static final Instant NOW = Instant.parse("2026-12-05T12:00:00Z");

  private final LivePriceService prices = mock(LivePriceService.class);
  private final MockMvc mvc =
      MockMvcBuilders.standaloneSetup(
              new MarketController(prices, mock(PriceStreamBroadcaster.class)))
          .build();

  @Test
  void returnsAllPricesWithExactDecimalStrings() throws Exception {
    when(prices.latestAll())
        .thenReturn(List.of(new LivePrice(ticker("BTCUSD", "67000.10"), false)));

    mvc.perform(get("/api/v1/market/tickers"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].symbol").value("BTCUSD"))
        .andExpect(jsonPath("$[0].lastPrice").value("67000.10"))
        .andExpect(jsonPath("$[0].bestBid").doesNotExist())
        .andExpect(jsonPath("$[0].stale").value(false));
  }

  @Test
  void looksUpOneSymbolCaseInsensitively() throws Exception {
    when(prices.latest("XAUTUSD"))
        .thenReturn(Optional.of(new LivePrice(ticker("XAUTUSD", "3650"), true)));

    mvc.perform(get("/api/v1/market/tickers/xautusd"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.symbol").value("XAUTUSD"))
        .andExpect(jsonPath("$.stale").value(true));
  }

  @Test
  void unknownSymbolIsNotFound() throws Exception {
    when(prices.latest("SOLUSD")).thenReturn(Optional.empty());

    mvc.perform(get("/api/v1/market/tickers/SOLUSD")).andExpect(status().isNotFound());
  }

  @Test
  void reportsFeedStatus() throws Exception {
    when(prices.status()).thenReturn(new PriceFeedStatus(StreamState.CONNECTED, NOW, NOW));
    when(prices.symbols()).thenReturn(List.of("BTCUSD"));

    mvc.perform(get("/api/v1/market/status"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.state").value("CONNECTED"))
        .andExpect(jsonPath("$.symbols[0]").value("BTCUSD"));
  }

  private static Ticker ticker(String symbol, String price) {
    BigDecimal value = new BigDecimal(price);
    return new Ticker(symbol, value, value, null, value, BigDecimal.TEN, NOW);
  }
}
