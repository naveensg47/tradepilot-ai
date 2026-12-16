package ai.tradepilot.execution.autopilot;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import ai.tradepilot.common.exchange.ExchangeGateway;
import ai.tradepilot.common.exchange.ExchangeOwner;
import ai.tradepilot.execution.trade.ManagedTrade;
import ai.tradepilot.execution.trade.TradeRepository;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** Start-up stops when exchange exposure would be left without an owner (ADR-0068). */
class ExchangeOwnerCheckTest {

  private static final UUID OWNER = UUID.randomUUID();
  private static final UUID OTHER = UUID.randomUUID();

  private final TradingAccountRepository accounts = mock(TradingAccountRepository.class);
  private final TradeRepository trades = mock(TradeRepository.class);
  private final ExchangeGateway exchange = mock(ExchangeGateway.class);

  private ExchangeOwnerCheck check(ExchangeOwner owner) {
    return new ExchangeOwnerCheck(owner, accounts, trades, exchange);
  }

  @Test
  void anExchangeAccountWithoutAnOwnerStopsStartUp() {
    when(accounts.exchangeAccount()).thenReturn(Optional.of(OWNER));
    assertThatThrownBy(() -> check(ExchangeOwner.none()).verify())
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("TRADEPILOT_TRADING_EXCHANGE_OWNER_ID");
  }

  @Test
  void aWrongOwnerStopsStartUp() {
    when(accounts.exchangeAccount()).thenReturn(Optional.of(OTHER));
    assertThatThrownBy(() -> check(ExchangeOwner.of(OWNER)).verify())
        .hasMessageContaining(OTHER.toString());
  }

  @Test
  void liveTradesOfAnotherAccountStopStartUp() {
    ManagedTrade live = mock(ManagedTrade.class);
    when(live.userId()).thenReturn(OTHER);
    when(trades.findLive()).thenReturn(List.of(live));
    assertThatThrownBy(() -> check(ExchangeOwner.of(OWNER)).verify())
        .hasMessageContaining("Live trades belong to");
  }

  @Test
  void theOwnerInExchangeModeStarts() {
    when(accounts.exchangeAccount()).thenReturn(Optional.of(OWNER));
    assertThatCode(() -> check(ExchangeOwner.of(OWNER)).verify()).doesNotThrowAnyException();
  }

  @Test
  void nothingOnTheExchangeStartsWithoutAnOwner() {
    when(accounts.exchangeAccount()).thenReturn(Optional.empty());
    when(exchange.tradingConfigured()).thenReturn(true);
    assertThatCode(() -> check(ExchangeOwner.none()).verify()).doesNotThrowAnyException();
  }

  @Test
  void invalidIdentifierDoesNotSelectAnOwner() {
    org.assertj.core.api.Assertions.assertThatThrownBy(() -> ExchangeOwner.parse("not-a-uuid"))
        .isInstanceOf(IllegalArgumentException.class);
  }
}
