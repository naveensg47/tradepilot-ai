package ai.tradepilot.api.market;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.DerivativesStats;
import ai.tradepilot.common.domain.Instrument;
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.context.MarketContextService;
import ai.tradepilot.marketdata.AnalysisCandlesSettings;
import ai.tradepilot.marketdata.CandleQueryService;
import ai.tradepilot.marketdata.InstrumentCatalog;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/** Web-layer tests of {@link MarketDataController} with mocked services. */
class MarketDataControllerTest {

  private final InstrumentCatalog instruments = mock(InstrumentCatalog.class);
  private final CandleQueryService candles = mock(CandleQueryService.class);
  private final MarketContextService context = mock(MarketContextService.class);
  private final MockMvc mvc =
      MockMvcBuilders.standaloneSetup(new MarketDataController(instruments, candles, context))
          .build();

  @Test
  void listsInstrumentsWithTickSize() throws Exception {
    when(instruments.all())
        .thenReturn(
            List.of(
                new Instrument(
                    1,
                    "XAUTUSD",
                    "perpetual_futures",
                    new BigDecimal("0.10"),
                    new BigDecimal("0.001"),
                    true)));

    mvc.perform(get("/api/v1/market/instruments"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].symbol").value("XAUTUSD"))
        .andExpect(jsonPath("$[0].tickSize").value("0.10"));
  }

  @Test
  void returnsCandlesWithUnixSeconds() throws Exception {
    Instant open = Instant.parse("2026-12-07T09:00:00Z");
    BigDecimal p = new BigDecimal("96000.5");
    when(candles.recent("BTCUSD", Timeframe.M15, 2))
        .thenReturn(List.of(new Candle("BTCUSD", Timeframe.M15, open, p, p, p, p, BigDecimal.TEN)));

    mvc.perform(get("/api/v1/market/candles/btcusd?timeframe=15m&limit=2"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].time").value(open.getEpochSecond()))
        .andExpect(jsonPath("$[0].close").value("96000.5"));
  }

  @Test
  void servesOneAndThreeMinuteCandles() throws Exception {
    Instant open = Instant.parse("2026-12-07T09:03:00Z");
    BigDecimal p = new BigDecimal("4310.2");
    for (Timeframe tf : List.of(Timeframe.M1, Timeframe.M3)) {
      when(candles.recent("XAUTUSD", tf, 5))
          .thenReturn(List.of(new Candle("XAUTUSD", tf, open, p, p, p, p, BigDecimal.ONE)));
      mvc.perform(get("/api/v1/market/candles/XAUTUSD?timeframe=" + tf.code() + "&limit=5"))
          .andExpect(status().isOk())
          .andExpect(jsonPath("$[0].time").value(open.getEpochSecond()));
    }
  }

  @Test
  void namesTheCandleSource() throws Exception {
    when(candles.source()).thenReturn(AnalysisCandlesSettings.Source.REAL_MARKET);

    mvc.perform(get("/api/v1/market/candle-source"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.source").value("REAL_MARKET"))
        .andExpect(jsonPath("$.label").value("Delta real market"));
  }

  @Test
  void rejectsUnsupportedTimeframes() throws Exception {
    mvc.perform(get("/api/v1/market/candles/BTCUSD?timeframe=30m"))
        .andExpect(status().isBadRequest());
    mvc.perform(get("/api/v1/market/candles/BTCUSD?timeframe=7h"))
        .andExpect(status().isBadRequest());
  }

  @Test
  void contextSaysWhenUnavailable() throws Exception {
    when(context.derivatives("BTCUSD")).thenReturn(Optional.empty());
    when(context.derivatives("XAUTUSD"))
        .thenReturn(
            Optional.of(
                new DerivativesStats(
                    "XAUTUSD", new BigDecimal("0.0125"), null, null, null, null, null)));

    mvc.perform(get("/api/v1/market/context/BTCUSD"))
        .andExpect(jsonPath("$.available").value(false));
    mvc.perform(get("/api/v1/market/context/xautusd"))
        .andExpect(jsonPath("$.available").value(true))
        .andExpect(jsonPath("$.fundingRatePct").value("0.0125"));
  }
}
