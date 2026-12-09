package ai.tradepilot.backtest.engine;

import static org.assertj.core.api.Assertions.assertThat;

import ai.tradepilot.common.domain.Direction;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

class BacktestMetricsTest {

  private static final Instant T = Instant.parse("2026-12-01T00:00:00Z");

  @Test
  void summarisesWinsLossesDrawdownAndProfitFactor() {
    List<BacktestTrade> trades =
        List.of(
            trade("100", "2", BacktestExitReason.TAKE_PROFIT),
            trade("-50", "-1", BacktestExitReason.STOP_LOSS),
            trade("-50", "-1", BacktestExitReason.STOP_LOSS),
            trade("150", "3", BacktestExitReason.TRAILING_STOP));
    List<EquityPoint> curve =
        List.of(point("1000"), point("1100"), point("1050"), point("1000"), point("1150"));

    BacktestMetrics m = BacktestMetrics.of(trades, new BigDecimal("1000"), curve);

    assertThat(m.trades()).isEqualTo(4);
    assertThat(m.winRatePct()).isEqualByComparingTo("50");
    assertThat(m.netPnl()).isEqualByComparingTo("150");
    assertThat(m.returnPct()).isEqualByComparingTo("15");
    assertThat(m.profitFactor()).isEqualByComparingTo("2.5");
    assertThat(m.averageR()).isEqualByComparingTo("0.75");
    // Peak 1100, low 1000 afterwards.
    assertThat(m.maxDrawdownPct()).isEqualByComparingTo("9.09");
    assertThat(m.longestLosingStreak()).isEqualTo(2);
    assertThat(m.exitReasons()).containsEntry(BacktestExitReason.STOP_LOSS, 2);
  }

  @Test
  void noTradesGiveEmptyRatiosAndAFlatBalance() {
    BacktestMetrics m =
        BacktestMetrics.of(List.of(), new BigDecimal("1000"), List.of(point("1000")));

    assertThat(m.winRatePct()).isNull();
    assertThat(m.profitFactor()).isNull();
    assertThat(m.averageR()).isNull();
    assertThat(m.endingEquity()).isEqualByComparingTo("1000");
    assertThat(m.maxDrawdownPct()).isEqualByComparingTo("0");
  }

  /** A trade with only the fields the metrics read. */
  private static BacktestTrade trade(String pnl, String r, BacktestExitReason reason) {
    BigDecimal one = BigDecimal.ONE;
    return new BacktestTrade(
        Direction.LONG,
        T,
        T,
        one,
        1,
        one,
        one,
        one,
        one,
        one,
        null,
        T,
        one,
        reason,
        BigDecimal.ONE,
        new BigDecimal(pnl),
        new BigDecimal(r));
  }

  /** A balance point. */
  private static EquityPoint point(String equity) {
    return new EquityPoint(T, new BigDecimal(equity));
  }
}
