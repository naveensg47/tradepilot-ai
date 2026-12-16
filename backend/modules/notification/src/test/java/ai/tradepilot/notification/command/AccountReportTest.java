package ai.tradepilot.notification.command;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import ai.tradepilot.common.domain.Position;
import ai.tradepilot.common.exchange.ExchangeGateway;
import ai.tradepilot.execution.autopilot.LivePriceBook;
import ai.tradepilot.execution.autopilot.TradingAccountService;
import ai.tradepilot.execution.autopilot.TradingMode;
import ai.tradepilot.notification.TestSettings;
import ai.tradepilot.risk.discipline.DisciplineEngine;
import ai.tradepilot.risk.discipline.DisciplineState;
import ai.tradepilot.risk.discipline.DisciplineStatus;
import ai.tradepilot.risk.discipline.KillSummary;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Unit tests for {@link AccountReport}: the plain-words status, exposure and panic summary. */
class AccountReportTest {

  private static final UUID USER = UUID.randomUUID();
  private static final Instant NOW = Instant.parse("2026-12-14T10:00:00Z");

  private final DisciplineEngine discipline = mock(DisciplineEngine.class);
  private final TradingAccountService accounts = mock(TradingAccountService.class);
  private final ExchangeGateway exchange = mock(ExchangeGateway.class);
  private final LivePriceBook prices = mock(LivePriceBook.class);
  private AccountReport report;

  @BeforeEach
  void setUp() {
    when(exchange.tradingConfigured()).thenReturn(true);
    when(exchange.isTestnet()).thenReturn(true);
    when(accounts.designatedOwner()).thenReturn(Optional.of(USER));
    when(accounts.modeOf(USER)).thenReturn(TradingMode.EXCHANGE);
    report =
        new AccountReport(
            discipline,
            accounts,
            exchange,
            prices,
            TestSettings.settings(),
            Clock.fixed(NOW, ZoneOffset.UTC));
  }

  @Test
  void missingOwnerCannotReadDelta() {
    when(accounts.designatedOwner()).thenReturn(Optional.empty());
    assertThat(report.exposure(USER).getFirst()).contains("designated exchange owner");
    org.mockito.Mockito.verify(exchange, org.mockito.Mockito.never()).getPositions();
  }

  @Test
  void exposureShowsPointsInTheTradesFavourForAShort() {
    when(exchange.getPositions())
        .thenReturn(List.of(new Position("XAUTUSD", -3, new BigDecimal("2650.5"))));
    when(exchange.getOpenOrders()).thenReturn(List.of());
    when(prices.price("XAUTUSD")).thenReturn(Optional.of(new BigDecimal("2646.0")));

    assertThat(report.exposure(USER))
        .containsExactly(
            "Open on Delta testnet:", "• Gold short 3 contracts from 2650.5, now +4.5 pts");
  }

  @Test
  void deltaTroubleIsSaidPlainly() {
    when(exchange.getPositions()).thenThrow(new IllegalStateException("timeout"));

    assertThat(report.exposure(USER).getFirst()).contains("Could not reach Delta");
  }

  @Test
  void statusSaysWhetherTheAutopilotIsOnAndTodaysResult() {
    when(discipline.evaluate(USER)).thenReturn(status(DisciplineState.ACTIVE));
    when(exchange.getPositions()).thenReturn(List.of());
    when(exchange.getOpenOrders()).thenReturn(List.of());

    assertThat(report.status(USER))
        .contains(
            "15:30 IST",
            "on, looking for trades",
            "Delta testnet",
            "-$3.10 · 2 of 4 trades",
            "Open on Delta testnet: nothing.",
            "/panic");
  }

  @Test
  void afterPanicListsWhatWasClosedAndAnyProblem() {
    String text =
        report.afterPanic(
            new KillSummary(
                NOW,
                List.of("XAUTUSD long 3 contracts"),
                List.of("XAUTUSD order 1", "XAUTUSD order 2"),
                List.of("Could not cancel BTCUSD order 3: timeout"),
                "Trading stays off."));

    assertThat(text)
        .contains(
            "Everything stopped at 15:30 IST",
            "Closed: XAUTUSD long 3 contracts",
            "Cancelled: 2 order(s)",
            "Check Delta now",
            "Could not cancel BTCUSD order 3",
            "Trading stays off.");
  }

  private static DisciplineStatus status(DisciplineState state) {
    return new DisciplineStatus(
        state,
        List.of(),
        null,
        new DisciplineStatus.Meters(
            new BigDecimal("1000"),
            new BigDecimal("-3.1"),
            new BigDecimal("30"),
            2,
            4,
            0,
            1,
            0,
            2,
            null,
            null),
        null,
        null,
        null,
        null,
        null,
        null,
        null);
  }
}
