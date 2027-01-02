package ai.tradepilot.api.indexes;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ai.tradepilot.common.domain.TradingStyle;
import ai.tradepilot.indexes.Candle;
import ai.tradepilot.indexes.IndexOptionSettings;
import ai.tradepilot.indexes.IndexSettings;
import ai.tradepilot.indexes.IndexSuggestion;
import ai.tradepilot.indexes.IndexSuggestionRepository;
import ai.tradepilot.indexes.IndexTradeFilms;
import ai.tradepilot.indexes.OptionLeg;
import ai.tradepilot.indexes.PaperTrade;
import ai.tradepilot.indexes.PaperTradeRepository;
import ai.tradepilot.indexes.PaperType;
import ai.tradepilot.indexes.Side;
import ai.tradepilot.workshop.Adoption;
import ai.tradepilot.workshop.StrategyCard;
import ai.tradepilot.workshop.StrategyShelf;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/** Web-layer test of {@link IndexPaperTradeController}. */
class IndexPaperTradeControllerTest {

  private static final LocalDate MONDAY = LocalDate.of(2027, 1, 4);
  private static final Instant NOW = Instant.parse("2027-01-04T10:30:00Z");

  private final StrategyShelf shelf = mock(StrategyShelf.class);
  private final IndexTradeFilms films = mock(IndexTradeFilms.class);
  private MockMvc web;

  @BeforeEach
  void setUp() {
    PaperTradeRepository trades = mock(PaperTradeRepository.class);
    IndexSuggestionRepository suggestions = mock(IndexSuggestionRepository.class);
    IndexSettings indexes = mock(IndexSettings.class);
    IndexOptionSettings options = mock(IndexOptionSettings.class);
    when(indexes.markets())
        .thenReturn(List.of(new IndexSettings.Market("NIFTY50", "Nifty 50", "^NSEI", 65)));
    when(options.enabled()).thenReturn(true);
    when(trades.between(any(), any()))
        .thenReturn(List.of(scalp(2, null, "0"), scalp(1, NOW.minusSeconds(3600), "1000")));
    when(suggestions.all())
        .thenReturn(
            List.of(
                new IndexSuggestion(
                    7L,
                    "NIFTY50",
                    MONDAY.minusDays(7),
                    Side.SELL,
                    IndexSuggestion.State.STOPPED,
                    new BigDecimal("200"),
                    new BigDecimal("400"),
                    65,
                    MONDAY.minusDays(6),
                    new BigDecimal("25000"),
                    MONDAY.minusDays(4),
                    new BigDecimal("25200"),
                    new BigDecimal("20"),
                    NOW.minusSeconds(604_800))));
    web =
        MockMvcBuilders.standaloneSetup(
                new IndexPaperTradeController(
                    trades,
                    suggestions,
                    indexes,
                    options,
                    shelf,
                    films,
                    Clock.fixed(NOW, ZoneOffset.UTC)))
            .build();
  }

  @Test
  void listsOptionTradesAndFuturesTogether() throws Exception {
    web.perform(get("/api/v1/indexes/trades"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.length()").value(3))
        .andExpect(jsonPath("$[0].id").value("P2"))
        .andExpect(jsonPath("$[0].state").value("OPEN"))
        .andExpect(jsonPath("$[0].legs[0].kind").value("CE"))
        .andExpect(jsonPath("$[0].legs[0].exit").isEmpty())
        .andExpect(jsonPath("$[1].netRupees").value(940))
        .andExpect(jsonPath("$[2].id").value("F7"))
        .andExpect(jsonPath("$[2].type").value("SWING"))
        .andExpect(jsonPath("$[2].exitReason").value("STOP"))
        .andExpect(jsonPath("$[2].netRupees").value(-14300));
    web.perform(get("/api/v1/indexes/trades").param("type", "SWING"))
        .andExpect(jsonPath("$.length()").value(1));
  }

  @Test
  void playsBackAnEndedTradeOnly() throws Exception {
    when(films.around(eq("P1"), any(), any(), eq(NOW.minusSeconds(3600))))
        .thenReturn(
            new IndexTradeFilms.Film(
                NOW.minusSeconds(9000),
                Duration.ofMinutes(5),
                List.of(new Candle(NOW.minusSeconds(9000), 1, 3, 1, 2)),
                true));
    web.perform(get("/api/v1/indexes/trades/P1/film"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.trade.id").value("P1"))
        .andExpect(jsonPath("$.candleSeconds").value(300))
        .andExpect(jsonPath("$.candles[0].high").value(3.0))
        .andExpect(jsonPath("$.note").isNotEmpty());
    web.perform(get("/api/v1/indexes/trades/P2/film")).andExpect(status().isConflict());
    web.perform(get("/api/v1/indexes/trades/P9/film")).andExpect(status().isNotFound());
  }

  @Test
  void addsUpOnlyEndedTrades() throws Exception {
    web.perform(get("/api/v1/indexes/summary"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.types.length()").value(4))
        .andExpect(jsonPath("$.types[0].type").value("SCALP"))
        .andExpect(jsonPath("$.types[0].open").value(1))
        .andExpect(jsonPath("$.types[0].today.trades").value(1))
        .andExpect(jsonPath("$.types[0].today.won").value(1))
        .andExpect(jsonPath("$.types[0].total.netRupees").value(940))
        .andExpect(jsonPath("$.types[0].total.chargesRupees").value(60))
        .andExpect(jsonPath("$.types[3].total.netRupees").value(-14300))
        .andExpect(jsonPath("$.types[3].today.trades").value(0))
        .andExpect(jsonPath("$.days[0].day").value("2026-12-31"))
        .andExpect(jsonPath("$.days[1].netRupees").value(940));
  }

  @Test
  void showsAPickedStrategyInPlaceOfTheBuiltInRule() throws Exception {
    StrategyCard card =
        StrategyCard.of(
            "NIFTY50", TradingStyle.SCALP, "Breakout", "5m", "In.", "Out.", Map.of("a", "1"));
    Adoption used = new Adoption(1, "zerodha", card, "Promising, not proven.", NOW, null);
    when(shelf.history("zerodha")).thenReturn(List.of(used));
    when(shelf.inUse("zerodha", "NIFTY50", TradingStyle.SCALP)).thenReturn(Optional.of(used));
    web.perform(get("/api/v1/indexes/summary"))
        .andExpect(jsonPath("$.types.length()").value(5))
        .andExpect(jsonPath("$.types[0].on").value(false))
        .andExpect(jsonPath("$.types[1].on").value(true))
        .andExpect(jsonPath("$.types[3].strategy").value(card.name()))
        .andExpect(jsonPath("$.types[3].on").value(true))
        .andExpect(jsonPath("$.types[3].pastTest").value("Promising, not proven."));
  }

  /** A scalp, running or ended. */
  private static PaperTrade scalp(long id, Instant closed, String gross) {
    BigDecimal price = new BigDecimal("100");
    return new PaperTrade(
        id,
        "NIFTY50",
        PaperType.SCALP,
        Side.BUY,
        "A push.",
        NOW.minusSeconds(7200),
        NOW.minusSeconds(7200 - id),
        NOW,
        65,
        new BigDecimal("25300"),
        new BigDecimal("25270"),
        new BigDecimal("25360"),
        List.of(new OptionLeg(Side.BUY, true, 25300, MONDAY.plusDays(1), price, price)),
        new BigDecimal("6500"),
        NOW,
        closed,
        closed == null ? null : new BigDecimal("25340"),
        closed == null ? null : PaperTrade.ExitReason.TIME,
        new BigDecimal(gross),
        new BigDecimal("60"));
  }
}
