package ai.tradepilot.execution.ledger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import ai.tradepilot.execution.autopilot.TradingAccountService;
import ai.tradepilot.execution.autopilot.TradingMode;
import ai.tradepilot.execution.autopilot.WalletEquity;
import ai.tradepilot.execution.precheck.PaperTradeLedger;
import ai.tradepilot.risk.discipline.TradeLedger.ClosedTrade;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Tests that paper and real trades add up, and where equity comes from in each mode. */
class AutopilotTradeLedgerTest {

  static final UUID USER = UUID.fromString("00000000-0000-0000-0000-000000000001");
  static final Instant RESET = Instant.parse("2026-12-08T18:30:00Z");

  private final PaperTradeLedger paper = mock(PaperTradeLedger.class);
  private final ExchangeTradeLedger exchange = mock(ExchangeTradeLedger.class);
  private final TradingAccountService accounts = mock(TradingAccountService.class);
  private final WalletEquity wallet = mock(WalletEquity.class);
  private AutopilotTradeLedger ledger;

  @BeforeEach
  void setUp() {
    ledger = new AutopilotTradeLedger(paper, exchange, accounts, wallet);
    when(paper.equityAt(any(), any())).thenReturn(new BigDecimal("10000"));
    when(paper.realizedPnlSince(any(), any())).thenReturn(new BigDecimal("-40"));
    when(exchange.realizedPnlSince(any(), any())).thenReturn(new BigDecimal("-60"));
    when(paper.entriesSince(any(), any())).thenReturn(1);
    when(exchange.entriesSince(any(), any())).thenReturn(2);
  }

  @Test
  void switchingModesNeverResetsTheCounters() {
    assertThat(ledger.entriesSince(USER, RESET)).isEqualTo(3);
  }

  /** IR-17 (Naveen, 16 Dec 2026): profit limits read only the current mode's trades. */
  @Test
  void profitIsCountedPerMode() {
    when(accounts.modeOf(USER)).thenReturn(TradingMode.PAPER);
    assertThat(ledger.realizedPnlSince(USER, RESET)).isEqualByComparingTo("-40");

    when(accounts.modeOf(USER)).thenReturn(TradingMode.EXCHANGE);
    assertThat(ledger.realizedPnlSince(USER, RESET)).isEqualByComparingTo("-60");
  }

  /** IR-17/18: the good-day peak also comes from the current mode only. */
  @Test
  void thePeakIsCountedPerMode() {
    when(paper.peakRealizedPnlSince(any(), any())).thenReturn(new BigDecimal("300"));
    when(exchange.peakRealizedPnlSince(any(), any())).thenReturn(new BigDecimal("20"));

    when(accounts.modeOf(USER)).thenReturn(TradingMode.EXCHANGE);
    assertThat(ledger.peakRealizedPnlSince(USER, RESET)).isEqualByComparingTo("20");
    when(accounts.modeOf(USER)).thenReturn(TradingMode.PAPER);
    assertThat(ledger.peakRealizedPnlSince(USER, RESET)).isEqualByComparingTo("300");
  }

  @Test
  void paperAccountsUsePaperEquity() {
    when(accounts.modeOf(USER)).thenReturn(TradingMode.PAPER);

    assertThat(ledger.equityAt(USER, RESET)).isEqualByComparingTo("10000");
  }

  @Test
  void exchangeAccountsUseTheWalletAsItWasAtTheReset() {
    when(accounts.modeOf(USER)).thenReturn(TradingMode.EXCHANGE);
    when(wallet.current()).thenReturn(new BigDecimal("4940"));

    // 4,940 now, after losing 60 since the reset -> 5,000 at the reset.
    assertThat(ledger.equityAt(USER, RESET)).isEqualByComparingTo("5000");
  }

  @Test
  void beforeTheFirstReadTheNewestTradesBalanceStandsIn() {
    when(accounts.modeOf(USER)).thenReturn(TradingMode.EXCHANGE);
    when(wallet.current()).thenThrow(new IllegalStateException("down"));
    when(exchange.recordedBalance(USER)).thenReturn(Optional.of(new BigDecimal("173")));
    when(exchange.realizedPnlSince(any(), any())).thenReturn(BigDecimal.ZERO);

    assertThat(ledger.equityAt(USER, RESET)).isEqualByComparingTo("173");
    assertThat(ledger.equityKnown(USER)).isFalse();

    when(wallet.lastKnown()).thenReturn(new BigDecimal("170"));
    assertThat(ledger.equityKnown(USER)).isTrue();
  }

  @Test
  void anUnreadableWalletFallsBackToTheLastBalance() {
    when(accounts.modeOf(USER)).thenReturn(TradingMode.EXCHANGE);
    when(wallet.current()).thenThrow(new IllegalStateException("down"));
    when(wallet.lastKnown()).thenReturn(new BigDecimal("4900"));

    assertThat(ledger.equityAt(USER, RESET)).isEqualByComparingTo("4960");
  }

  @Test
  void mergesClosedTradesNewestFirst() {
    ClosedTrade older =
        new ClosedTrade("BTCUSD", RESET.plusSeconds(60), BigDecimal.ONE, BigDecimal.ONE);
    ClosedTrade newer =
        new ClosedTrade("XAUTUSD", RESET.plusSeconds(120), BigDecimal.ONE, BigDecimal.ONE);
    when(paper.recentClosed(any(), anyInt())).thenReturn(List.of(older));
    when(exchange.recentClosed(any(), anyInt())).thenReturn(List.of(newer));

    assertThat(ledger.recentClosed(USER, 1)).containsExactly(newer);
  }

  @Test
  void theNewestTrendTradeOfBothModesCounts() {
    ClosedTrade older =
        new ClosedTrade("BTCUSD", RESET.plusSeconds(60), BigDecimal.ONE, BigDecimal.ONE);
    ClosedTrade newer =
        new ClosedTrade("XAUTUSD", RESET.plusSeconds(120), BigDecimal.ONE, BigDecimal.ONE);
    when(paper.lastTrendTrade(any())).thenReturn(Optional.of(newer));
    when(exchange.lastTrendTrade(any())).thenReturn(Optional.of(older));

    assertThat(ledger.lastTrendTrade(USER)).contains(newer);
  }
}
