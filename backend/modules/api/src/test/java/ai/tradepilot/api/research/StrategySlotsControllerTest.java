package ai.tradepilot.api.research;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ai.tradepilot.backtest.research.adopt.AdoptionService;
import ai.tradepilot.backtest.research.adopt.StrategyTrial;
import ai.tradepilot.backtest.research.adopt.StrategyTrialService;
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.common.domain.TradingStyle;
import ai.tradepilot.common.exchange.ExchangeVenue;
import ai.tradepilot.common.strategy.AdoptedStrategy;
import ai.tradepilot.common.strategy.SetupFamily;
import ai.tradepilot.signal.adopted.AdoptedStrategyRunner;
import ai.tradepilot.signal.adopted.StrategyTrades;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/** Web-layer tests of {@link StrategySlotsController}. */
class StrategySlotsControllerTest {

  private static final UUID USER = UUID.randomUUID();
  private static final Instant ADOPTED = Instant.parse("2026-12-25T10:00:00Z");
  private static final String URL = "/api/v1/adopted-strategies/live";

  private final AdoptionService adoptions = mock(AdoptionService.class);
  private final AdoptedStrategyRunner runner = mock(AdoptedStrategyRunner.class);
  private final StrategyTrades trades = mock(StrategyTrades.class);
  private final StrategyTrialService trials = mock(StrategyTrialService.class);

  @SuppressWarnings("unchecked")
  private final ObjectProvider<AdoptedStrategyRunner> provider = mock(ObjectProvider.class);

  private final MockMvc mvc =
      MockMvcBuilders.standaloneSetup(
              new StrategySlotsController(
                  adoptions, provider, trades, trials, () -> ExchangeVenue.LIVE))
          .build();

  @Test
  void joinsEachStrategyWithItsNewestCheckAndItsTrades() throws Exception {
    when(adoptions.active(USER))
        .thenReturn(List.of(strategy(5, TradingStyle.INTRADAY), strategy(6, TradingStyle.SWING)));
    when(provider.getIfAvailable()).thenReturn(runner);
    when(runner.checks())
        .thenReturn(
            List.of(
                new AdoptedStrategyRunner.Check(
                    "XAUTUSD", TradingStyle.INTRADAY, ADOPTED.plusSeconds(900), "No signal."),
                new AdoptedStrategyRunner.Check(
                    "XAUTUSD", TradingStyle.SWING, ADOPTED.minusSeconds(900), "The one before.")));
    when(trades.results(any(), eq(ExchangeVenue.LIVE)))
        .thenReturn(List.of(new StrategyTrades.Result(5, 1, 4, 3, new BigDecimal("6.40"))));

    mvc.perform(get(URL).principal(USER::toString))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].adoptedStrategyId").value(5))
        .andExpect(jsonPath("$[0].note").value("No signal."))
        .andExpect(jsonPath("$[0].venue").value("LIVE"))
        .andExpect(jsonPath("$[0].open").value(1))
        .andExpect(jsonPath("$[0].closed").value(4))
        .andExpect(jsonPath("$[0].wins").value(3))
        .andExpect(jsonPath("$[0].pnl").value(6.4))
        .andExpect(jsonPath("$[1].style").value("SWING"))
        .andExpect(jsonPath("$[1].note").doesNotExist())
        .andExpect(jsonPath("$[1].closed").value(0));
  }

  @Test
  void worksWithMarketDataSwitchedOff() throws Exception {
    when(adoptions.active(USER)).thenReturn(List.of(strategy(5, TradingStyle.SCALP)));

    mvc.perform(get(URL).principal(USER::toString))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].checkedAt").doesNotExist());
  }

  @Test
  void saysHowATrialIsGoing() throws Exception {
    when(adoptions.active(USER))
        .thenReturn(List.of(strategy(5, TradingStyle.INTRADAY), strategy(6, TradingStyle.SWING)));
    when(trials.progress(USER))
        .thenReturn(
            Map.of(
                5L,
                new StrategyTrialService.Progress(
                    2,
                    3,
                    ADOPTED.plusSeconds(259_200),
                    new StrategyTrial.Practice(0, 1, 0, -1.05),
                    false)));

    mvc.perform(get(URL).principal(USER::toString))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].trial.day").value(2))
        .andExpect(jsonPath("$[0].trial.days").value(3))
        .andExpect(jsonPath("$[0].trial.practice.totalR").value(-1.05))
        .andExpect(jsonPath("$[0].trial.extended").value(false))
        .andExpect(jsonPath("$[1].trial").doesNotExist());
  }

  @Test
  void theTraderCanStartAStrategyBeforeItsTrialIsOver() throws Exception {
    when(trials.startNow(USER, 5)).thenReturn(true);

    mvc.perform(post(URL + "/5/start").principal(USER::toString)).andExpect(status().isNoContent());
    mvc.perform(post(URL + "/6/start").principal(USER::toString)).andExpect(status().isNotFound());
  }

  private static AdoptedStrategy strategy(long id, TradingStyle style) {
    return new AdoptedStrategy(
        id,
        "XAUTUSD",
        style,
        SetupFamily.BREAKOUT,
        Timeframe.M15,
        Map.of("lookback", 20),
        new BigDecimal("8"),
        new BigDecimal("25"),
        BigDecimal.ZERO,
        24,
        "gold-" + id,
        ADOPTED);
  }
}
