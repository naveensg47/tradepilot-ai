package ai.tradepilot.execution.manager;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import ai.tradepilot.execution.trade.ExchangeRecheck;
import ai.tradepilot.execution.trade.ManagedTrade;
import ai.tradepilot.execution.trade.TradeRepository;
import ai.tradepilot.risk.discipline.ExchangeSyncStatus;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Unit tests for {@link TrialMakesWay}: a market is free only once the exchange confirms it. */
class TrialMakesWayTest {

  private static final UUID USER = UUID.fromString("00000000-0000-0000-0000-000000000001");
  private static final String GOLD = "XAUTUSD";

  private final TradeManager manager = mock(TradeManager.class);
  private final TradeRepository trades = mock(TradeRepository.class);
  private final ExchangeRecheck exchange = mock(ExchangeRecheck.class);
  private final ExchangeSyncStatus sync = mock(ExchangeSyncStatus.class);
  private final ManagedTrade live = mock(ManagedTrade.class);
  private final TrialMakesWay trial =
      new TrialMakesWay(manager, trades, exchange, sync, Duration.ZERO);

  @BeforeEach
  void setUp() {
    when(live.userId()).thenReturn(USER);
    when(live.symbol()).thenReturn(GOLD);
    when(sync.readyForEntry(USER)).thenReturn(true);
    when(manager.endTrialTrade(USER, GOLD)).thenReturn(true);
  }

  @Test
  void waitsUntilTheTradeIsRecordedAsClosed() {
    when(trades.findLive())
        .thenReturn(List.of(live))
        .thenReturn(List.of(live))
        .thenReturn(List.of());

    assertThat(trial.free(USER, GOLD)).isTrue();
    verify(exchange, times(3)).reconcile();
  }

  @Test
  void waitsUntilNoOrderIsLeftOver() {
    when(trades.findLive()).thenReturn(List.of());
    when(sync.readyForEntry(USER)).thenReturn(true, false, true);

    assertThat(trial.free(USER, GOLD)).isTrue();
    verify(exchange, times(2)).reconcile();
  }

  @Test
  void givesUpWhenTheExchangeDoesNotConfirm() {
    when(trades.findLive()).thenReturn(List.of(live));

    assertThat(trial.free(USER, GOLD)).isFalse();
    verify(exchange, times(6)).reconcile();
  }

  @Test
  void aFailedCancelIsCheckedOnTheExchangeAndTriedAgain() {
    when(manager.endTrialTrade(USER, GOLD))
        .thenThrow(new IllegalStateException("already filled"))
        .thenReturn(true);
    when(trades.findLive()).thenReturn(List.of(live)).thenReturn(List.of());

    assertThat(trial.free(USER, GOLD)).isTrue();
    verify(manager, times(2)).endTrialTrade(USER, GOLD);
  }

  @Test
  void anotherTradeKeepsTheMarket() {
    when(manager.endTrialTrade(USER, GOLD)).thenReturn(false);

    assertThat(trial.free(USER, GOLD)).isFalse();
    verify(exchange, never()).reconcile();
  }

  @Test
  void nothingIsClosedWhileTheAccountDoesNotMatchTheExchange() {
    when(sync.readyForEntry(USER)).thenReturn(false);

    assertThat(trial.free(USER, GOLD)).isFalse();
    verify(manager, never()).endTrialTrade(any(), any());
  }
}
