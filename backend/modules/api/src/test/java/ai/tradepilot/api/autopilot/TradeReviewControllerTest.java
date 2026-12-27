package ai.tradepilot.api.autopilot;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ai.tradepilot.analysis.tradereview.TradeCause;
import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.common.exchange.ExchangeOwner;
import ai.tradepilot.common.exchange.ExchangeVenue;
import ai.tradepilot.execution.trade.TradeRepository;
import ai.tradepilot.signal.tradereview.ClosedTrade;
import ai.tradepilot.signal.tradereview.PricePath;
import ai.tradepilot.signal.tradereview.TradeReview;
import ai.tradepilot.signal.tradereview.TradeReviewRepository;
import ai.tradepilot.signal.tradereview.TradeReviewSettings;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/** Web-layer tests of {@link TradeReviewController} (ADR-0135). */
class TradeReviewControllerTest {

  private static final UUID OWNER = UUID.fromString("11111111-1111-1111-1111-111111111111");
  private static final String URL = "/api/v1/autopilot/trade-reviews";

  private final TradeReviewRepository reviews = mock(TradeReviewRepository.class);
  private final TradeRepository trades = mock(TradeRepository.class);
  private final MockMvc mvc =
      MockMvcBuilders.standaloneSetup(
              new TradeReviewController(
                  reviews,
                  new TradeReviewSettings(true, true, Duration.ofDays(3), Duration.ofHours(4)),
                  ExchangeOwner.of(OWNER),
                  Clock.systemUTC(),
                  trades))
          .build();

  @Test
  void showsTheReviewsAndWhatRepeats() throws Exception {
    when(reviews.findSince(eq(OWNER), any())).thenReturn(List.of(review(3), review(2), review(1)));
    when(trades.venuesOf(List.of(3L, 2L, 1L))).thenReturn(Map.of(3L, ExchangeVenue.LIVE));

    mvc.perform(get(URL).principal(OWNER::toString))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.days").value(30))
        .andExpect(jsonPath("$.reviews[0].tradeId").value(3))
        .andExpect(jsonPath("$.reviews[0].cause").value("stop too close"))
        .andExpect(jsonPath("$.reviews[0].pnl").value("-2.10"))
        .andExpect(jsonPath("$.reviews[0].venue").value("LIVE"))
        .andExpect(jsonPath("$.reviews[1].venue").value("TESTNET"))
        .andExpect(
            jsonPath("$.reviews[0].after")
                .value(
                    "the price reached target 1 after all, after going 3 points further against the"
                        + " trade."))
        .andExpect(jsonPath("$.patterns[0].symbol").value("XAUTUSD"))
        .andExpect(
            jsonPath("$.patterns[0].text")
                .value(
                    "3 of 3 trades that hit the stop went on to reach target 1 within 4 hours."));
  }

  @Test
  void onlyTheOwnerAndASensiblePeriod() throws Exception {
    mvc.perform(get(URL).principal(() -> UUID.randomUUID().toString()))
        .andExpect(status().isForbidden());
    mvc.perform(get(URL + "?days=0").principal(OWNER::toString)).andExpect(status().isBadRequest());
  }

  private static TradeReview review(long id) {
    return new TradeReview(
        new ClosedTrade(
            id,
            "XAUTUSD",
            Direction.LONG,
            "BREAKOUT",
            "SCALP",
            Instant.EPOCH,
            Instant.EPOCH.plusSeconds(600),
            new BigDecimal("3600"),
            new BigDecimal("3594"),
            new BigDecimal("3594"),
            new BigDecimal("3610"),
            false,
            new BigDecimal("-2.10"),
            BigDecimal.ONE,
            BigDecimal.TWO,
            "STOP_LOSS",
            null,
            null,
            null),
        Instant.EPOCH,
        true,
        TradeCause.STOP_TOO_CLOSE,
        "right",
        "wrong",
        "lesson",
        null,
        new BigDecimal("5"),
        new BigDecimal("6"),
        new PricePath.After(true, new BigDecimal("18"), new BigDecimal("3")),
        "facts",
        "v",
        null,
        0,
        0);
  }
}
