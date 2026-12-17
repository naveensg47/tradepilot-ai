package ai.tradepilot.journal.execution;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Every number of the execution report, checked by hand on a small set of orders. */
class ExecutionQualityCalculatorTest {

  private static final Instant T0 = Instant.parse("2026-12-14T10:00:00Z");

  @Test
  void measuresFillsSlippageAndTimes() {
    List<ExecutionTrade> trades =
        List.of(
            // Gold long planned 4000, stop 3990, filled 4001: 1 point worse, 0.1 R.
            filled(1, "XAUTUSD", "LONG", "4000", "3990", "4001", true, 2, 30),
            // Gold short planned 4010, stop 4020, filled 4010.5: selling higher is 0.5 better,
            // -0.05 R.
            filled(2, "XAUTUSD", "SHORT", "4010", "4020", "4010.5", true, 4, 10),
            // BTC long planned 90000, stop 89800, filled 89990: 10 better, -0.05 R.
            filled(3, "BTCUSD", "LONG", "90000", "89800", "89990", false, 6, 50),
            unfilled(4, "BTCUSD", "EXPIRED"),
            rejected(5, "XAUTUSD", "Could not read your Delta balance, so no order was sent."),
            rejected(6, "XAUTUSD", "Could not read your Delta balance, so no order was sent."),
            unfilled(7, "XAUTUSD", "WAITING_FOR_ENTRY"));

    ExecutionQualityReport r = ExecutionQualityCalculator.compute(null, trades);

    assertThat(r.sent()).isEqualTo(7);
    assertThat(r.filled()).isEqualTo(3);
    assertThat(r.unfilled()).isEqualTo(1);
    assertThat(r.rejected()).isEqualTo(2);
    assertThat(r.pending()).isEqualTo(1);
    assertThat(r.fillRatePct()).isEqualTo(75.0);
    // (0.1 - 0.05 - 0.05) / 3
    assertThat(r.averageSlippageR()).isEqualTo(0.0);
    assertThat(r.betterOrEqualPct()).isEqualTo(66.67);
    // Signal to send: 2, 4, 6 s and 0 for the others; sorted 0,0,0,0,2,4,6 -> median 0, p90 6.
    assertThat(r.signalToSendMedianSeconds()).isEqualTo(0L);
    assertThat(r.signalToSendP90Seconds()).isEqualTo(6L);
    // Send to fill: 30, 10, 50 -> median 30, p90 50.
    assertThat(r.sendToFillMedianSeconds()).isEqualTo(30L);
    assertThat(r.sendToFillP90Seconds()).isEqualTo(50L);
    assertThat(r.topRejectReasons()).hasSize(1);
    assertThat(r.topRejectReasons().getFirst().count()).isEqualTo(2);

    ExecutionQualityReport.Line gold = r.bySymbol().get(1);
    assertThat(gold.key()).isEqualTo("XAUTUSD");
    assertThat(gold.averageSlippagePoints()).isEqualTo(0.25);
    assertThat(gold.worstSlippagePoints()).isEqualTo(1.0);
    assertThat(gold.fillRatePct()).isEqualTo(100.0);
    ExecutionQualityReport.Line btc = r.bySymbol().getFirst();
    assertThat(btc.averageSlippagePoints()).isEqualTo(-10.0);
    assertThat(btc.fillRatePct()).isEqualTo(50.0);

    assertThat(r.bySource())
        .extracting(ExecutionQualityReport.Line::key)
        .containsExactly("READ", "READY_TRADE");
    assertThat(r.bySource().get(1).averageSlippagePoints()).isNull();
    assertThat(r.recent().getFirst().tradeId()).isEqualTo(7);
  }

  @Test
  void emptyPeriodHasNoDivisionByZero() {
    ExecutionQualityReport r = ExecutionQualityCalculator.compute(T0, List.of());

    assertThat(r.sent()).isZero();
    assertThat(r.fillRatePct()).isNull();
    assertThat(r.averageSlippageR()).isNull();
    assertThat(r.sendToFillMedianSeconds()).isNull();
    assertThat(r.totalFees()).isEqualByComparingTo("0");
    assertThat(r.bySymbol()).isEmpty();
  }

  @Test
  void feesAreMeasuredAgainstTheMoneyRisked() {
    ExecutionTrade closed =
        new ExecutionTrade(
            9,
            "BTCUSD",
            "LONG",
            "CLOSED",
            false,
            T0,
            T0,
            T0.plusSeconds(5),
            new BigDecimal("90000"),
            new BigDecimal("90000"),
            new BigDecimal("89800"),
            1,
            new BigDecimal("0.4"),
            new BigDecimal("2"),
            null);

    ExecutionQualityReport r = ExecutionQualityCalculator.compute(null, List.of(closed));

    assertThat(r.totalFees()).isEqualByComparingTo("0.4");
    assertThat(r.averageFeesR()).isEqualTo(0.2);
  }

  @Test
  void paperModeWithNoOrdersIsNotApplicableNotZero() {
    ExecutionQualityReport paper = ExecutionQualityCalculator.compute(T0, List.of(), "PAPER", 0);
    ExecutionQualityReport exchange =
        ExecutionQualityCalculator.compute(T0, List.of(), "EXCHANGE", 0);

    // R10: paper mode sends no orders, so its "0 sent" is not a result.
    assertThat(paper.ordersApplicable()).isFalse();
    assertThat(paper.mode()).isEqualTo("PAPER");
    assertThat(paper.fillRatePct()).isNull();
    // On the exchange an empty period is a real result.
    assertThat(exchange.ordersApplicable()).isTrue();
    // A paper account that sent orders earlier in the period still shows them.
    assertThat(
            ExecutionQualityCalculator.compute(
                    T0, List.of(unfilled(1, "BTCUSD", "EXPIRED")), "PAPER", 0)
                .ordersApplicable())
        .isTrue();
  }

  @Test
  void unknownFeesAreCountedAsUnknownNotZero() {
    ExecutionTrade known = closed(9, "0.4");
    ExecutionTrade unknown = closed(10, null);

    ExecutionQualityReport r =
        ExecutionQualityCalculator.compute(null, List.of(known, unknown), "EXCHANGE", 0);

    assertThat(r.feesUnknown()).isEqualTo(1);
    assertThat(r.totalFees()).isEqualByComparingTo("0.4");
    assertThat(r.averageFeesR()).isEqualTo(0.2);
  }

  @Test
  void delayedFillsFromEarlierOrdersAreLinkedNotRecounted() {
    ExecutionQualityReport r =
        ExecutionQualityCalculator.compute(
            T0, List.of(unfilled(1, "BTCUSD", "EXPIRED")), "EXCHANGE", 2);

    assertThat(r.filledFromEarlier()).isEqualTo(2);
    assertThat(r.sent()).isEqualTo(1);
    assertThat(r.filled()).isZero();
  }

  /** A closed trade risking 2 with these fees ({@code null} for unknown). */
  private static ExecutionTrade closed(long id, String fees) {
    return new ExecutionTrade(
        id,
        "BTCUSD",
        "LONG",
        "CLOSED",
        false,
        T0,
        T0,
        T0.plusSeconds(5),
        new BigDecimal("90000"),
        new BigDecimal("90000"),
        new BigDecimal("89800"),
        1,
        fees == null ? null : new BigDecimal(fees),
        new BigDecimal("2"),
        null);
  }

  /** A filled order; {@code toSend} and {@code toFill} in seconds. */
  private static ExecutionTrade filled(
      long id,
      String symbol,
      String direction,
      String planned,
      String stop,
      String fill,
      boolean ready,
      int toSend,
      int toFill) {
    Instant sent = T0.plusSeconds(id * 60);
    return new ExecutionTrade(
        id,
        symbol,
        direction,
        "OPEN",
        ready,
        sent.minusSeconds(toSend),
        sent,
        sent.plusSeconds(toFill),
        new BigDecimal(planned),
        new BigDecimal(fill),
        new BigDecimal(stop),
        1,
        null,
        null,
        null);
  }

  /** An order with nothing filled. */
  private static ExecutionTrade unfilled(long id, String symbol, String status) {
    Instant sent = T0.plusSeconds(id * 60);
    return new ExecutionTrade(
        id,
        symbol,
        "LONG",
        status,
        false,
        sent,
        sent,
        null,
        new BigDecimal("100"),
        null,
        new BigDecimal("99"),
        0,
        null,
        null,
        null);
  }

  /** A refused order. */
  private static ExecutionTrade rejected(long id, String symbol, String why) {
    Instant sent = T0.plusSeconds(id * 60);
    return new ExecutionTrade(
        id,
        symbol,
        "LONG",
        "REJECTED",
        true,
        sent,
        sent,
        null,
        new BigDecimal("100"),
        null,
        new BigDecimal("99"),
        0,
        null,
        null,
        why);
  }
}
