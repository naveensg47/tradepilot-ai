package ai.tradepilot.journal.performance;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Every number of the report, checked by hand on a small set of trades. */
class PerformanceCalculatorTest {

  private static final DisciplineRecord CLEAN = new DisciplineRecord(3, 0, 1, 0);
  private static final Instant T0 = Instant.parse("2026-12-01T00:00:00Z");

  @Test
  void computesTheStandardNumbers() {
    // +30, -10, +20, -15, -5 on a 1000 balance, each risking 10.
    List<ClosedTrade> trades =
        List.of(
            trade(1, "BTCUSD", "30"),
            trade(2, "BTCUSD", "-10"),
            trade(3, "XAUTUSD", "20"),
            trade(4, "XAUTUSD", "-15"),
            trade(5, "BTCUSD", "-5"));

    PerformanceReport r = PerformanceCalculator.compute(null, trades, CLEAN);

    assertThat(r.trades()).isEqualTo(5);
    assertThat(r.wins()).isEqualTo(2);
    assertThat(r.winRatePct()).isEqualTo(40.0);
    assertThat(r.netPnl()).isEqualByComparingTo("20");
    assertThat(r.fees()).isEqualByComparingTo("2.5");
    assertThat(r.averageWin()).isEqualByComparingTo("25");
    assertThat(r.averageLoss()).isEqualByComparingTo("-10");
    assertThat(r.expectancy()).isEqualByComparingTo("4");
    assertThat(r.expectancyR()).isEqualTo(0.4);
    assertThat(r.profitFactor()).isEqualTo(1.67); // 50 won / 30 lost
    assertThat(r.bestTrade()).isEqualByComparingTo("30");
    assertThat(r.worstTrade()).isEqualByComparingTo("-15");
    // Running result 30, 20, 40, 25, 20: deepest fall 40 -> 20 = 20 below a 1040 high.
    assertThat(r.maxDrawdown()).isEqualByComparingTo("20");
    assertThat(r.maxDrawdownPct()).isEqualTo(1.92);
    assertThat(r.longestWinStreak()).isEqualTo(1);
    assertThat(r.longestLossStreak()).isEqualTo(2);
    assertThat(r.currentStreak()).isEqualTo(-2);
    assertThat(r.bySymbol())
        .extracting(PerformanceReport.SymbolLine::symbol, PerformanceReport.SymbolLine::trades)
        .containsExactly(
            org.assertj.core.groups.Tuple.tuple("BTCUSD", 3),
            org.assertj.core.groups.Tuple.tuple("XAUTUSD", 2));
    assertThat(r.bySymbol().getFirst().netPnl()).isEqualByComparingTo("15");
    assertThat(r.equityCurve()).hasSize(5);
    assertThat(r.equityCurve().get(2).cumulativePnl()).isEqualByComparingTo("40");
    assertThat(r.discipline()).isEqualTo(CLEAN);
  }

  @Test
  void emptyAndAllWinningPeriodsHaveNoDivisionByZero() {
    PerformanceReport empty = PerformanceCalculator.compute(T0, List.of(), CLEAN);
    assertThat(empty.winRatePct()).isNull();
    assertThat(empty.expectancy()).isEqualByComparingTo("0");
    assertThat(empty.profitFactor()).isNull();
    assertThat(empty.maxDrawdownPct()).isNull();
    assertThat(empty.currentStreak()).isZero();

    PerformanceReport allWins =
        PerformanceCalculator.compute(
            T0, List.of(trade(1, "BTCUSD", "5"), trade(2, "BTCUSD", "7")), CLEAN);
    assertThat(allWins.profitFactor()).isNull();
    assertThat(allWins.averageLoss()).isNull();
    assertThat(allWins.maxDrawdown()).isEqualByComparingTo("0");
    assertThat(allWins.currentStreak()).isEqualTo(2);
  }

  @Test
  void breakEvenCountsAsALoss() {
    PerformanceReport r =
        PerformanceCalculator.compute(null, List.of(trade(1, "BTCUSD", "0")), CLEAN);
    assertThat(r.wins()).isZero();
    assertThat(r.losses()).isEqualTo(1);
  }

  /** A trade on a 1000 balance that risked 10 and paid 0.5 in fees. */
  @Test
  void unknownFeesAreReportedAsUnknownNotZero() {
    ClosedTrade unknownFees =
        new ClosedTrade(
            9,
            "BTCUSD",
            "LONG",
            T0,
            T0.plusSeconds(600),
            new BigDecimal("4"),
            null,
            BigDecimal.TEN,
            new BigDecimal("1000"));

    PerformanceReport r =
        PerformanceCalculator.compute(
            null, List.of(trade(1, "BTCUSD", "5"), unknownFees), CLEAN, "PAPER");

    assertThat(r.feesUnknown()).isEqualTo(1);
    assertThat(r.fees()).isEqualByComparingTo("0.5");
    assertThat(r.mode()).isEqualTo("PAPER");
    assertThat(r.netPnl()).isEqualByComparingTo("9");
  }

  /** Buys and sells, and each kind of market, each add up to the whole report (U08). */
  @Test
  void splitsBySideAndMarketKindAndTheCountsReconcile() {
    List<ClosedTrade> trades =
        List.of(
            trade(1, "BTCUSD", "LONG", "30", "TRENDING_UP"),
            trade(2, "XAUTUSD", "SHORT", "-10", "RANGING"),
            trade(3, "XAUTUSD", "LONG", "20", "TRENDING_UP"),
            trade(4, "BTCUSD", "SHORT", "-15", null),
            trade(5, "BTCUSD", "LONG", "-5", "RANGING"));

    PerformanceReport r = PerformanceCalculator.compute(null, trades, CLEAN);

    assertThat(r.bySide())
        .extracting(PerformanceReport.GroupLine::key)
        .containsExactly("LONG", "SHORT");
    PerformanceReport.GroupLine buys = r.bySide().get(0);
    assertThat(buys.trades()).isEqualTo(3);
    assertThat(buys.wins()).isEqualTo(2);
    assertThat(buys.winRatePct()).isEqualTo(66.7);
    assertThat(buys.netPnl()).isEqualByComparingTo("45");
    assertThat(buys.expectancy()).isEqualByComparingTo("15");
    PerformanceReport.GroupLine sells = r.bySide().get(1);
    assertThat(sells.trades()).isEqualTo(2);
    assertThat(sells.wins()).isZero();
    assertThat(sells.netPnl()).isEqualByComparingTo("-25");

    assertThat(r.byMarketKind())
        .extracting(PerformanceReport.GroupLine::key)
        .containsExactly("TRENDING_UP", "RANGING", PerformanceReport.UNKNOWN_KIND);
    assertThat(r.byMarketKind().get(0).netPnl()).isEqualByComparingTo("50");
    assertThat(r.byMarketKind().get(1).trades()).isEqualTo(2);
    assertThat(r.byMarketKind().get(2).trades()).isEqualTo(1);

    // Counts and money reconcile with the totals: nothing dropped, nothing counted twice.
    assertThat(r.bySide().stream().mapToInt(PerformanceReport.GroupLine::trades).sum())
        .isEqualTo(r.trades());
    assertThat(r.byMarketKind().stream().mapToInt(PerformanceReport.GroupLine::trades).sum())
        .isEqualTo(r.trades());
    assertThat(
            r.byMarketKind().stream()
                .map(PerformanceReport.GroupLine::netPnl)
                .reduce(BigDecimal.ZERO, BigDecimal::add))
        .isEqualByComparingTo(r.netPnl());
  }

  /** With no trades both sides are still listed at zero, and no market kind is. */
  @Test
  void emptyPeriodKeepsBothSidesAndNoMarketKinds() {
    PerformanceReport r = PerformanceCalculator.compute(null, List.of(), CLEAN);

    assertThat(r.bySide())
        .hasSize(2)
        .allSatisfy(line -> {
          assertThat(line.trades()).isZero();
          assertThat(line.winRatePct()).isNull();
          assertThat(line.expectancy()).isNull();
        });
    assertThat(r.byMarketKind()).isEmpty();
  }

  /** A closed trade with a side and a market kind, otherwise like {@link #trade}. */
  static ClosedTrade trade(long id, String symbol, String side, String pnl, String regime) {
    Instant closed = T0.plusSeconds(id * 3600);
    return new ClosedTrade(
        id,
        symbol,
        side,
        closed.minusSeconds(600),
        closed,
        new BigDecimal(pnl),
        new BigDecimal("0.5"),
        BigDecimal.TEN,
        new BigDecimal("1000"),
        regime);
  }

  static ClosedTrade trade(long id, String symbol, String pnl) {
    Instant closed = T0.plusSeconds(id * 3600);
    return new ClosedTrade(
        id,
        symbol,
        "LONG",
        closed.minusSeconds(600),
        closed,
        new BigDecimal(pnl),
        new BigDecimal("0.5"),
        BigDecimal.TEN,
        new BigDecimal("1000"));
  }
}
