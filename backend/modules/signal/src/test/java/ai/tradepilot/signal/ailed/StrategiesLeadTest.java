package ai.tradepilot.signal.ailed;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.common.domain.TradingStyle;
import ai.tradepilot.common.exchange.ExchangeGateway;
import ai.tradepilot.common.strategy.AdoptedStrategies;
import ai.tradepilot.common.strategy.AdoptedStrategy;
import ai.tradepilot.common.strategy.SetupFamily;
import ai.tradepilot.common.strategy.StrategyInForce;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;

/** Tests on which markets the adopted strategies lead (ADR-0144). */
class StrategiesLeadTest {

  private static final List<String> BOTH = List.of("XAUTUSD", "BTCUSD");

  private static final AdoptedStrategy STRATEGY =
      new AdoptedStrategy(
          5,
          "XAUTUSD",
          TradingStyle.SWING,
          SetupFamily.BREAKOUT,
          Timeframe.H1,
          Map.of(),
          BigDecimal.ONE,
          BigDecimal.TEN,
          BigDecimal.ZERO,
          24,
          "gold",
          Instant.EPOCH);

  private final AdoptedStrategies adopted = mock(AdoptedStrategies.class);
  private final ExchangeGateway exchange = mock(ExchangeGateway.class);

  @BeforeEach
  void aSwingStrategyOnGoldOnTheTestnet() {
    when(adopted.forSignals(any(), any())).thenReturn(Optional.empty());
    when(adopted.forSignals(eq("XAUTUSD"), eq(TradingStyle.SWING)))
        .thenReturn(Optional.of(StrategyInForce.single(STRATEGY)));
    when(exchange.isTestnet()).thenReturn(true);
  }

  @Test
  void onlyAMarketWithAStrategyInUseIsLed() {
    assertThat(lead(true).among(BOTH)).containsExactly("XAUTUSD");
  }

  @Test
  void aStrategyOnTrialDoesNotSlowTheAiDown() {
    when(adopted.onTrial(5L)).thenReturn(true);
    assertThat(lead(true).among(BOTH)).isEmpty();
  }

  @Test
  void theRealAccountAndTheSwitchLeaveTheUsualPace() {
    assertThat(lead(false).among(BOTH)).isEmpty();
    when(exchange.isTestnet()).thenReturn(false);
    assertThat(lead(true).among(BOTH)).isEmpty();
  }

  @Test
  void aFailedLookupNeverStopsTheAi() {
    when(adopted.forSignals(any(), any())).thenThrow(new IllegalStateException("database down"));
    assertThat(lead(true).among(BOTH)).isEmpty();
  }

  private StrategiesLead lead(boolean enabled) {
    return new StrategiesLead(
        new StrategiesLeadSettings(enabled, 4), provider(adopted), provider(exchange));
  }

  @SuppressWarnings("unchecked")
  private static <T> ObjectProvider<T> provider(T bean) {
    ObjectProvider<T> provider = mock(ObjectProvider.class);
    when(provider.getIfAvailable()).thenReturn(bean);
    return provider;
  }
}
