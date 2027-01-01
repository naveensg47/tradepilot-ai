package ai.tradepilot.risk.discipline;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import ai.tradepilot.common.domain.ExchangeOrder;
import ai.tradepilot.common.domain.OrderRequest;
import ai.tradepilot.common.domain.OrderSide;
import ai.tradepilot.common.domain.OrderState;
import ai.tradepilot.common.domain.OrderType;
import ai.tradepilot.common.domain.Position;
import ai.tradepilot.common.exchange.ExchangeGateway;
import ai.tradepilot.common.exchange.ExchangeOwner;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;

/** Tests the kill switch: order of steps, summary, failures and the delayed resume. */
class KillSwitchTest extends DisciplineFixture {

  private final ExchangeGateway exchange = mock(ExchangeGateway.class);
  private KillSwitch killSwitch;

  @BeforeEach
  void setUp() {
    killSwitch =
        new KillSwitch(
            engine,
            repository,
            exchange,
            DisciplineProperties.defaults(),
            clock,
            ExchangeOwner.of(USER),
            new KillGate(engine, clock));
  }

  @Test
  void unknownOwnerOnlyPausesPersonalTrading() {
    killSwitch =
        new KillSwitch(
            engine,
            repository,
            exchange,
            DisciplineProperties.defaults(),
            clock,
            ExchangeOwner.none(),
            new KillGate(engine, clock));
    when(exchange.tradingConfigured()).thenReturn(false);
    KillSummary summary = killSwitch.kill(USER);
    org.mockito.Mockito.verify(exchange, org.mockito.Mockito.never()).getPositions();
    org.mockito.Mockito.verify(exchange, org.mockito.Mockito.never()).getOpenOrders();
    assertThat(summary.closedPositions()).isEmpty();
    assertThat(summary.failures()).isEmpty();
    assertThat(engine.evaluate(USER).state()).isEqualTo(DisciplineState.KILLED);
  }

  @Test
  void unknownOwnerWithAKeyWarnsThatNothingWasClosed() {
    killSwitch =
        new KillSwitch(
            engine,
            repository,
            exchange,
            DisciplineProperties.defaults(),
            clock,
            ExchangeOwner.none(),
            new KillGate(engine, clock));
    when(exchange.tradingConfigured()).thenReturn(true);
    KillSummary summary = killSwitch.kill(USER);
    org.mockito.Mockito.verify(exchange, org.mockito.Mockito.never()).getPositions();
    org.mockito.Mockito.verify(exchange, org.mockito.Mockito.never())
        .placeOrder(org.mockito.ArgumentMatchers.any());
    assertThat(summary.failures()).singleElement().asString().contains("No exchange owner is set");
    assertThat(engine.evaluate(USER).state()).isEqualTo(DisciplineState.KILLED);
  }

  @Test
  void lateFillAfterFirstFlatReadRequiresAttentionWithoutAnotherOrder() {
    when(exchange.getPositions())
        .thenReturn(List.of())
        .thenReturn(List.of())
        .thenReturn(List.of(new Position("BTCUSD", 3, new BigDecimal("96000"))));
    KillSummary result = killSwitch.kill(USER);
    assertThat(result.failures())
        .containsExactly("BTCUSD long 3 contracts still open. Close it on the exchange now.");
    org.mockito.Mockito.verify(exchange, org.mockito.Mockito.never())
        .placeOrder(org.mockito.ArgumentMatchers.any());
    assertThat(engine.evaluate(USER).state()).isEqualTo(DisciplineState.KILLED);
  }

  @Test
  void failedFinalSnapshotDoesNotReportAnAcknowledgedClose() {
    when(exchange.getPositions())
        .thenReturn(List.of(new Position("BTCUSD", 3, new BigDecimal("96000"))))
        .thenThrow(new IllegalStateException("timeout"));
    KillSummary result = killSwitch.kill(USER);
    assertThat(result.closedPositions()).isEmpty();
    assertThat(result.failures()).containsExactly("Position closure unverified: timeout");
  }

  @Test
  void aPositionLeftAfterTheFirstCheckGetsExactlyOneMoreClose() {
    when(exchange.getPositions())
        .thenReturn(List.of(new Position("BTCUSD", 3, new BigDecimal("96000"))))
        .thenReturn(List.of(new Position("BTCUSD", 3, new BigDecimal("96000"))))
        .thenReturn(List.of());
    KillSummary result = killSwitch.kill(USER);
    assertThat(result.failures()).isEmpty();
    assertThat(result.closedPositions()).containsExactly("BTCUSD long 3 contracts");
    org.mockito.Mockito.verify(exchange, org.mockito.Mockito.times(2))
        .placeOrder(org.mockito.ArgumentMatchers.any());
  }

  @Test
  void oneStuckPositionDoesNotHideAnotherThatClosed() {
    Position gold = new Position("XAUTUSD", -2, new BigDecimal("2650"));
    Position btc = new Position("BTCUSD", 3, new BigDecimal("96000"));
    when(exchange.getPositions()).thenReturn(List.of(gold, btc)).thenReturn(List.of(btc));
    KillSummary result = killSwitch.kill(USER);
    assertThat(result.closedPositions()).containsExactly("XAUTUSD short 2 contracts");
    assertThat(result.failures())
        .containsExactly("BTCUSD long 3 contracts still open. Close it on the exchange now.");
  }

  @Test
  void anEntryWaitingOnTheGateIsNotSentAfterAKill() {
    KillGate gate = new KillGate(engine, clock);
    killSwitch.kill(USER);
    boolean[] sent = {false};
    assertThat(gate.runIfNotKilled(USER, () -> sent[0] = true)).isFalse();
    assertThat(sent[0]).isFalse();
  }

  @Test
  void acknowledgedCloseFollowedByAnOutageKeepsTheStop() {
    Position btc = new Position("BTCUSD", 3, new BigDecimal("96000"));
    when(exchange.getPositions())
        .thenReturn(List.of(btc))
        .thenThrow(new IllegalStateException("offline"));
    when(exchange.getOpenOrders()).thenReturn(List.of(stop(7001)));
    when(exchange.placeOrder(org.mockito.ArgumentMatchers.any())).thenReturn(order(9002));

    KillSummary result = killSwitch.kill(USER);

    org.mockito.Mockito.verify(exchange, org.mockito.Mockito.never()).cancelOrder("BTCUSD", 7001);
    assertThat(result.closedPositions()).isEmpty();
    assertThat(result.failures()).contains("Position closure unverified: offline");
  }

  @Test
  void aCloseThatOnlyShowsAfterThePauseStillClearsTheStop() {
    Position btc = new Position("BTCUSD", 3, null);
    when(exchange.getPositions())
        .thenReturn(List.of(btc))
        .thenReturn(List.of(btc))
        .thenReturn(List.of());
    when(exchange.getOpenOrders())
        .thenReturn(List.of(stop(7001)))
        .thenReturn(List.of(stop(7001)))
        .thenReturn(List.of(stop(7001)))
        .thenReturn(List.of());

    KillSummary result = killSwitch.kill(USER);

    org.mockito.Mockito.verify(exchange).cancelOrder("BTCUSD", 7001);
    assertThat(result.failures()).isEmpty();
  }

  @Test
  void unreadableOrdersDoNotStopTheKill() {
    when(exchange.getPositions()).thenReturn(List.of());
    when(exchange.getOpenOrders()).thenThrow(new IllegalStateException("offline"));

    KillSummary result = killSwitch.kill(USER);

    assertThat(result.failures()).contains("Order cancellation unverified: offline");
  }

  @Test
  void acknowledgedCloseWithPositionStillPresentKeepsTheStop() {
    when(exchange.getPositions()).thenReturn(List.of(new Position("BTCUSD", 3, null)));
    when(exchange.getOpenOrders()).thenReturn(List.of(stop(7001)));

    KillSummary result = killSwitch.kill(USER);

    org.mockito.Mockito.verify(exchange, org.mockito.Mockito.never()).cancelOrder("BTCUSD", 7001);
    assertThat(result.closedPositions()).isEmpty();
  }

  @Test
  void acknowledgementsDoNotProveClosure() {
    when(exchange.getPositions())
        .thenReturn(List.of(new Position("BTCUSD", 3, new BigDecimal("96000"))));
    when(exchange.getOpenOrders()).thenReturn(List.of(order(9001)));
    KillSummary result = killSwitch.kill(USER);
    assertThat(result.closedPositions()).isEmpty();
    assertThat(result.cancelledOrders()).isEmpty();
    assertThat(result.failures()).hasSize(2);
  }

  @Test
  void closesPositionsReduceOnlyThenCancelsOrders() {
    when(exchange.getPositions())
        .thenReturn(List.of(new Position("BTCUSD", 3, new BigDecimal("96000"))))
        .thenReturn(List.of());
    when(exchange.getOpenOrders()).thenReturn(List.of(order(9001))).thenReturn(List.of());

    KillSummary summary = killSwitch.kill(USER);

    assertThat(summary.closedPositions()).containsExactly("BTCUSD long 3 contracts");
    assertThat(summary.cancelledOrders()).containsExactly("BTCUSD order 9001");
    assertThat(summary.failures()).isEmpty();
    ArgumentCaptor<OrderRequest> close = ArgumentCaptor.forClass(OrderRequest.class);
    InOrder order = inOrder(exchange);
    order.verify(exchange).placeOrder(close.capture());
    order.verify(exchange).cancelOrder("BTCUSD", 9001);
    assertThat(close.getValue().side()).isEqualTo(OrderSide.SELL);
    assertThat(close.getValue().type()).isEqualTo(OrderType.MARKET);
    assertThat(close.getValue().reduceOnly()).isTrue();
    assertThat(engine.evaluate(USER).state()).isEqualTo(DisciplineState.KILLED);
  }

  @Test
  void missingExchangeKeyIsReportedButTheKillHolds() {
    when(exchange.getPositions())
        .thenThrow(new IllegalStateException("Delta API credentials are not configured"));
    when(exchange.getOpenOrders())
        .thenThrow(new IllegalStateException("Delta API credentials are not configured"));

    KillSummary summary = killSwitch.kill(USER);

    assertThat(summary.failures()).hasSize(4).allMatch(f -> f.contains("no exchange key"));
    assertThat(repository.profiles.get(USER).killedAt()).isEqualTo(NOW);
  }

  @Test
  void aTakeProfitAloneCannotConfirmStopProtection() {
    when(exchange.getPositions()).thenReturn(List.of(new Position("BTCUSD", 3, null)));
    ExchangeOrder target =
        new ExchangeOrder(
            7002,
            null,
            "BTCUSD",
            OrderSide.SELL,
            OrderType.MARKET,
            3,
            3,
            null,
            OrderState.PENDING,
            NOW,
            null,
            null,
            true,
            ai.tradepilot.common.domain.StopKind.TAKE_PROFIT);
    when(exchange.getOpenOrders()).thenReturn(List.of(target));

    KillSummary result = killSwitch.kill(USER);

    assertThat(result.failures()).noneMatch(f -> f.contains("stop was left in place"));
  }

  @Test
  void aSellStopCannotConfirmProtectionForAnOpenShort() {
    when(exchange.getPositions()).thenReturn(List.of(new Position("BTCUSD", -3, null)));
    when(exchange.getOpenOrders()).thenReturn(List.of(stop(7001)));

    KillSummary result = killSwitch.kill(USER);

    assertThat(result.failures()).noneMatch(f -> f.contains("stop was left in place"));
  }

  @Test
  void anUndersizedStopCannotConfirmProtectionForTheWholePosition() {
    when(exchange.getPositions()).thenReturn(List.of(new Position("BTCUSD", 5, null)));
    when(exchange.getOpenOrders()).thenReturn(List.of(stop(7001)));

    KillSummary result = killSwitch.kill(USER);

    assertThat(result.failures()).noneMatch(f -> f.contains("stop was left in place"));
  }

  @Test
  void pressingTwiceIsSafe() {
    when(exchange.getPositions()).thenReturn(List.of());
    when(exchange.getOpenOrders()).thenReturn(List.of());

    killSwitch.kill(USER);
    KillSummary second = killSwitch.kill(USER);

    assertThat(second.failures()).isEmpty();
    assertThat(engine.evaluate(USER).state()).isEqualTo(DisciplineState.KILLED);
  }

  @Test
  void resumeTakesEffectOnlyAtTheNextReset() {
    when(exchange.getPositions()).thenReturn(List.of());
    when(exchange.getOpenOrders()).thenReturn(List.of());
    killSwitch.kill(USER);

    DisciplineStatus status = killSwitch.requestResume(USER);

    assertThat(status.state()).isEqualTo(DisciplineState.KILLED);
    assertThat(status.resumeAt()).isEqualTo(NEXT_RESET);
    clock.set(NEXT_RESET);
    assertThat(engine.evaluate(USER).state()).isEqualTo(DisciplineState.ACTIVE);
    assertThat(repository.profiles.get(USER).killedAt()).isNull();
  }

  @Test
  void resumeWithoutAKillIsRefused() {
    assertThatThrownBy(() -> killSwitch.requestResume(USER))
        .isInstanceOf(IllegalStateException.class);
  }

  @Test
  void clientOrderIdFitsDelta() {
    assertThat(KillSwitch.clientOrderId("XAUTUSD", Instant.parse("2026-12-08T06:00:00Z"), 1))
        .hasSizeLessThanOrEqualTo(32)
        .startsWith("kill1-XAUTUSD-");
  }

  /** An open BTC order. */
  private static ExchangeOrder order(long id) {
    return ExchangeOrder.basic(
        id,
        null,
        "BTCUSD",
        OrderSide.BUY,
        OrderType.LIMIT,
        1,
        1,
        BigDecimal.ONE,
        OrderState.OPEN,
        NOW);
  }

  /** A reduce-only exchange stop on Bitcoin (the protection of an open buy). */
  private static ExchangeOrder stop(long id) {
    return new ExchangeOrder(
        id,
        null,
        "BTCUSD",
        OrderSide.SELL,
        OrderType.MARKET,
        3,
        3,
        new BigDecimal("95000"),
        OrderState.OPEN,
        NOW,
        null,
        null,
        true,
        ai.tradepilot.common.domain.StopKind.STOP_LOSS);
  }

  /** The kill switch with a given list of unconfirmed entries. */
  private KillSwitch withUnresolved(UnresolvedEntries unresolved) {
    return new KillSwitch(
        engine,
        repository,
        exchange,
        DisciplineProperties.defaults(),
        clock,
        ExchangeOwner.of(USER),
        new KillGate(engine, clock),
        unresolved);
  }

  /**
   * IR-13: the close of a position is refused; its reduce-only stop is kept so the position is not
   * left unprotected, while the entry order is still cancelled.
   */
  @Test
  void aPositionThatWouldNotCloseKeepsItsStop() {
    Position btc = new Position("BTCUSD", 3, new BigDecimal("96000"));
    when(exchange.getPositions()).thenReturn(List.of(btc));
    when(exchange.placeOrder(org.mockito.ArgumentMatchers.any()))
        .thenThrow(new IllegalStateException("rejected"));
    when(exchange.getOpenOrders())
        .thenReturn(List.of(stop(7001), order(9001)))
        .thenReturn(List.of(stop(7001)));

    KillSummary result = killSwitch.kill(USER);

    org.mockito.Mockito.verify(exchange).cancelOrder("BTCUSD", 9001);
    org.mockito.Mockito.verify(exchange, org.mockito.Mockito.never()).cancelOrder("BTCUSD", 7001);
    assertThat(result.cancelledOrders()).containsExactly("BTCUSD order 9001");
    assertThat(result.closedPositions()).isEmpty();
    assertThat(result.failures())
        .contains(
            "BTCUSD long 3 contracts still open. Close it on the exchange now. Its exchange stop"
                + " was left in place.")
        .noneMatch(f -> f.contains("order(s) still open"));
    assertThat(result.resumeInfo()).startsWith("Check exchange exposure");
  }

  /**
   * IR-13: positions unreadable at the start: every reduce-only order is kept, entries cancelled.
   */
  @Test
  void unreadablePositionsKeepEveryStopAndNeverReportFlat() {
    when(exchange.getPositions()).thenThrow(new IllegalStateException("timeout"));
    when(exchange.getOpenOrders()).thenReturn(List.of(stop(7001), order(9001)));

    KillSummary result = killSwitch.kill(USER);

    org.mockito.Mockito.verify(exchange).cancelOrder("BTCUSD", 9001);
    org.mockito.Mockito.verify(exchange, org.mockito.Mockito.never()).cancelOrder("BTCUSD", 7001);
    assertThat(result.closedPositions()).isEmpty();
    assertThat(result.failures()).contains("Position closure unverified: timeout");
    assertThat(result.resumeInfo()).doesNotContain("No open orders or positions");
  }

  /** IR-13: a kept stop is cancelled once the first check reads its market flat. */
  @Test
  void aKeptStopIsCancelledOnceTheMarketReadsFlat() {
    Position btc = new Position("BTCUSD", 3, new BigDecimal("96000"));
    when(exchange.getPositions()).thenReturn(List.of(btc)).thenReturn(List.of());
    when(exchange.placeOrder(org.mockito.ArgumentMatchers.any()))
        .thenThrow(new IllegalStateException("rejected"));
    when(exchange.getOpenOrders()).thenReturn(List.of(stop(7001))).thenReturn(List.of());

    KillSummary result = killSwitch.kill(USER);

    org.mockito.Mockito.verify(exchange).cancelOrder("BTCUSD", 7001);
    assertThat(result.cancelledOrders()).containsExactly("BTCUSD order 7001");
  }

  /**
   * IR-13: an entry sent before the kill whose answer was lost may still fill, so the summary names
   * it and never calls the account flat, even when both checks saw nothing open.
   */
  @Test
  void anUnconfirmedEntryIsNamedAndTheAccountIsNotCalledFlat() {
    killSwitch = withUnresolved(user -> List.of("BTCUSD buy 5 contracts (tp-41)"));

    KillSummary result = killSwitch.kill(USER);

    assertThat(result.failures())
        .containsExactly(
            "Entry BTCUSD buy 5 contracts (tp-41) was sent but never confirmed by the exchange. It"
                + " may still fill: check the exchange.");
    assertThat(result.resumeInfo()).startsWith("Check exchange exposure");
  }

  /** IR-13: if unconfirmed entries cannot be read, that is said instead of calling it flat. */
  @Test
  void unreadableUnconfirmedEntriesAreReported() {
    killSwitch =
        withUnresolved(user -> {
          throw new IllegalStateException("database down");
        });

    KillSummary result = killSwitch.kill(USER);

    assertThat(result.failures())
        .containsExactly("Could not check for unconfirmed entries: database down");
  }
}
