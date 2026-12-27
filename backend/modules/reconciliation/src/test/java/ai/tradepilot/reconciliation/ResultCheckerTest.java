package ai.tradepilot.reconciliation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.common.domain.ExchangeOrder;
import ai.tradepilot.common.domain.OrderFill;
import ai.tradepilot.common.domain.OrderSide;
import ai.tradepilot.common.domain.OrderState;
import ai.tradepilot.common.domain.OrderType;
import ai.tradepilot.common.domain.StopKind;
import ai.tradepilot.common.exchange.ExchangeException;
import ai.tradepilot.common.exchange.ExchangeGateway;
import ai.tradepilot.common.exchange.ExchangeVenue;
import ai.tradepilot.execution.autopilot.TradingAccountService;
import ai.tradepilot.execution.manager.InMemoryTradeManagementRepository;
import ai.tradepilot.execution.trade.ExitReason;
import ai.tradepilot.execution.trade.InMemoryTradeRepository;
import ai.tradepilot.execution.trade.ManagedTrade;
import ai.tradepilot.execution.trade.TradeEventType;
import ai.tradepilot.execution.trade.TradeLock;
import ai.tradepilot.execution.trade.TradeStatus;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Tests correcting recorded results from Delta's fills, and leaving alone what is not proven. */
class ResultCheckerTest {

  private static final UUID USER = UUID.fromString("00000000-0000-0000-0000-000000000001");
  private static final Instant ENTERED = Instant.parse("2026-12-20T10:00:00Z");
  private static final Instant CLOSED = ENTERED.plusSeconds(3600);

  private final ExchangeGateway exchange = mock(ExchangeGateway.class);
  private final TradingAccountService accounts = mock(TradingAccountService.class);
  private final InMemoryTradeRepository trades = new InMemoryTradeRepository();
  private ResultChecker checker;

  @BeforeEach
  void setUp() {
    when(exchange.tradingConfigured()).thenReturn(true);
    when(exchange.venue()).thenReturn(ExchangeVenue.TESTNET);
    when(accounts.designatedOwner()).thenReturn(Optional.of(USER));
    checker =
        new ResultChecker(
            exchange,
            trades,
            new InMemoryTradeManagementRepository(),
            accounts,
            new TradeLock(),
            Clock.fixed(CLOSED.plusSeconds(86_400), ZoneOffset.UTC));
  }

  /** 6 of 10 sold at target 1, Delta's stop closed the other 4, but all 10 were booked there. */
  @Test
  void aStopAfterTargetOneIsCorrectedAndTheOldResultKept() {
    ManagedTrade t = closed("99000", "-10.40");
    delta(
        List.of(
            fill(1, OrderSide.BUY, 10, "100000", 0),
            fill(3, OrderSide.SELL, 6, "102000", 600),
            fill(2, OrderSide.SELL, 4, "99000", 3500)),
        List.of(
            order(1, OrderSide.BUY, 10, "100000", "0.20", null),
            order(2, OrderSide.SELL, 10, "99000", "0.08", StopKind.STOP_LOSS),
            order(3, OrderSide.SELL, 6, "102000", "0.12", null)));

    checker.check();

    ManagedTrade now = trades.only();
    // 6 x 2,000 - 4 x 1,000 = 8,000 points x 0.001 = 8.00, minus 0.40 fees.
    assertThat(now.pnl()).isEqualByComparingTo("7.60");
    assertThat(now.exitPrice()).isEqualByComparingTo("100800");
    assertThat(now.fees()).isEqualByComparingTo("0.40");
    assertThat(now.exitReason()).isEqualTo(ExitReason.STOP_LOSS);
    assertThat(now.closedAt()).as("still counts on its own day").isEqualTo(CLOSED);
    assertThat(now.note()).isEqualTo("Result corrected from Delta's fills. It first said -$10.40.");
    assertThat(trades.events(t.id()))
        .singleElement()
        .satisfies(e -> {
          assertThat(e.type()).isEqualTo(TradeEventType.RESULT_CORRECTED);
          assertThat(e.detail()).contains("Before: -10.40 (OTHER at 99000, fees 0.40)");
        });
  }

  /** The exit of the trade before, seconds earlier, and the next trade's entry are left out. */
  @Test
  void theTradesBeforeAndAfterAreNotCounted() {
    closed("105000", "49.60");
    delta(
        List.of(
            fill(9, OrderSide.SELL, 10, "105000", -20),
            fill(1, OrderSide.BUY, 10, "100000", 0),
            fill(2, OrderSide.SELL, 10, "99000", 3590),
            fill(7, OrderSide.BUY, 5, "99010", 3620)),
        List.of(
            order(9, OrderSide.SELL, 10, "105000", "0.20", null),
            order(1, OrderSide.BUY, 10, "100000", "0.20", null),
            order(2, OrderSide.SELL, 10, "99000", "0.20", StopKind.STOP_LOSS)));

    checker.check();

    assertThat(trades.only().pnl()).isEqualByComparingTo("-10.40");
  }

  /** A right result is not touched, and is not read again until the next start. */
  @Test
  void aRightResultStaysAndIsCheckedOnce() {
    closed("99000", "-10.40");
    delta(stoppedFills(), stoppedOrders());

    checker.check();
    checker.check();

    assertThat(trades.events).isEmpty();
    verify(exchange, times(1)).getFills(any(), any(), any());
  }

  /** Someone traded the same market by hand in between: nobody can tell which exit is whose. */
  @Test
  void anotherOrderInTheMiddleLeavesTheTradeAlone() {
    closed("99000", "-99");
    delta(
        List.of(
            fill(1, OrderSide.BUY, 10, "100000", 0),
            fill(8, OrderSide.BUY, 5, "100100", 60),
            fill(2, OrderSide.SELL, 10, "99000", 3500)),
        stoppedOrders());

    checker.check();

    assertThat(trades.only().pnl()).isEqualByComparingTo("-99");
    assertThat(trades.events).isEmpty();
  }

  /** Missing fills, a missing order or prices that disagree prove nothing. */
  @Test
  void incompleteOrConflictingHistoryLeavesTheTradeAlone() {
    ManagedTrade t = closed("99000", "-99");

    assertThat(FillAudit.audit(t, List.of(), List.of()).proven()).isFalse();
    assertThat(FillAudit.audit(t, stoppedFills().subList(0, 1), stoppedOrders()).proven())
        .isFalse();
    assertThat(FillAudit.audit(t, stoppedFills(), stoppedOrders().subList(0, 1)).proven())
        .isFalse();
    assertThat(FillAudit.audit(t, stoppedFills().subList(1, 2), stoppedOrders()).proven())
        .isFalse();
    List<ExchangeOrder> otherPrice =
        List.of(
            order(1, OrderSide.BUY, 10, "100000", "0.20", null),
            order(2, OrderSide.SELL, 10, "98000", "0.20", StopKind.STOP_LOSS));
    assertThat(FillAudit.audit(t, stoppedFills(), otherPrice).proven()).isFalse();
    assertThat(FillAudit.audit(t, stoppedFills(), stoppedOrders()).proven()).isTrue();
  }

  /** Delta down: nothing is written and the trade is tried again. */
  @Test
  void aFailedReadIsTriedAgain() {
    closed("99000", "-99");
    when(exchange.getFills(any(), any(), any()))
        .thenThrow(new ExchangeException("down", "server", true, null));
    checker.run();
    assertThat(trades.only().pnl()).isEqualByComparingTo("-99");

    reset(exchange);
    when(exchange.tradingConfigured()).thenReturn(true);
    when(exchange.venue()).thenReturn(ExchangeVenue.TESTNET);
    delta(stoppedFills(), stoppedOrders());
    checker.run();
    assertThat(trades.only().pnl()).isEqualByComparingTo("-10.40");
  }

  /** The other Delta account's trades cannot be read with this key, so they are left alone. */
  @Test
  void onlyTheAccountInUseIsChecked() {
    closed("99000", "-99");
    when(exchange.venue()).thenReturn(ExchangeVenue.LIVE);

    checker.check();

    verify(exchange, times(0)).getFills(any(), any(), any());
  }

  private static List<OrderFill> stoppedFills() {
    return List.of(
        fill(1, OrderSide.BUY, 10, "100000", 0), fill(2, OrderSide.SELL, 10, "99000", 3500));
  }

  private static List<ExchangeOrder> stoppedOrders() {
    return List.of(
        order(1, OrderSide.BUY, 10, "100000", "0.20", null),
        order(2, OrderSide.SELL, 10, "99000", "0.20", StopKind.STOP_LOSS));
  }

  /** What Delta returns for the trade's time. */
  private void delta(List<OrderFill> fills, List<ExchangeOrder> orders) {
    when(exchange.getFills(eq("BTCUSD"), any(), any())).thenReturn(fills);
    when(exchange.getOrderHistory(eq("BTCUSD"), any(), any())).thenReturn(orders);
  }

  private static OrderFill fill(long order, OrderSide side, long size, String price, long after) {
    return new OrderFill(
        order, "BTCUSD", side, size, new BigDecimal(price), ENTERED.plusSeconds(after));
  }

  private static ExchangeOrder order(
      long id, OrderSide side, long size, String price, String fee, StopKind kind) {
    return new ExchangeOrder(
        id,
        null,
        "BTCUSD",
        side,
        OrderType.MARKET,
        size,
        0,
        null,
        OrderState.FILLED,
        ENTERED,
        new BigDecimal(price),
        new BigDecimal(fee),
        kind != null,
        kind);
  }

  /** A closed long trade of 10 contracts from 100,000 with the result the app recorded. */
  private ManagedTrade closed(String exit, String pnl) {
    ManagedTrade t =
        new ManagedTrade(
            null,
            1,
            9,
            USER,
            "BTCUSD",
            Direction.LONG,
            TradeStatus.CLOSED,
            "tp-1",
            1L,
            10,
            10,
            new BigDecimal("0.001"),
            new BigDecimal("100000"),
            new BigDecimal("99000"),
            new BigDecimal("105000"),
            new BigDecimal("100000"),
            new BigDecimal(exit),
            new BigDecimal("0.40"),
            new BigDecimal(pnl),
            new BigDecimal("0.5"),
            new BigDecimal("10"),
            new BigDecimal("2000"),
            ExitReason.OTHER,
            null,
            ENTERED.plusSeconds(60),
            ENTERED,
            ENTERED,
            CLOSED,
            CLOSED);
    return trades.insert(t).orElseThrow();
  }
}
