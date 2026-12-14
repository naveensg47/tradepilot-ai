package ai.tradepilot.backtest.mapreplay;

import static org.assertj.core.api.Assertions.assertThat;

import ai.tradepilot.backtest.mapreplay.MapReplayReport.Stats;
import ai.tradepilot.backtest.mapreplay.MapReplayReport.WindowSummary;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The replay's totals and the 95% range of its expectancy, checked by hand. */
class MapReplaySummaryTest {

  @Test
  void countsOutcomesAndAddsUpFinishedTrades() {
    List<ReplayResult> results =
        List.of(
            traded(1, "XAUTUSD", 2.0, 1.0, 4),
            traded(2, "XAUTUSD", -1.0, -1.0, -2),
            traded(3, "BTCUSD", 1.0, 0.5, 100),
            other(4, ReplayOutcome.NOT_TRIGGERED),
            other(5, ReplayOutcome.CHASED),
            other(6, ReplayOutcome.STILL_OPEN));

    WindowSummary w = MapReplaySummary.window(ReplayWindow.AS_LIVED, results);

    assertThat(w.ideas()).isEqualTo(6);
    assertThat(w.notTriggered()).isEqualTo(1);
    assertThat(w.chased()).isEqualTo(1);
    assertThat(w.stillOpen()).isEqualTo(1);
    Stats plan = w.planRule();
    assertThat(plan.trades()).isEqualTo(3);
    assertThat(plan.wins()).isEqualTo(2);
    assertThat(plan.winRatePct()).isEqualTo(66.67);
    assertThat(plan.averageR()).isEqualTo(0.17); // 0.5 / 3
    assertThat(plan.lowR()).isNull(); // under 10 trades
    assertThat(plan.netPointsBySymbol())
        .containsEntry("XAUTUSD", 2.0)
        .containsEntry("BTCUSD", 100.0);
    assertThat(w.tp1Rule().totalR()).isEqualTo(2.0);
  }

  @Test
  void tenTradesOrMoreGetANinetyFivePercentRange() {
    List<ReplayResult> results = new ArrayList<>();
    for (int i = 0; i < 10; i++) {
      double r = i % 2 == 0 ? 1.0 : -1.0; // mean 0, sample sd 1.054
      results.add(traded(i, "XAUTUSD", r, r, r));
    }

    Stats s = MapReplaySummary.window(ReplayWindow.AS_LIVED, results).planRule();

    assertThat(s.averageR()).isEqualTo(0.0);
    // 1.96 x 1.054 / sqrt(10) = 0.65
    assertThat(s.lowR()).isEqualTo(-0.65);
    assertThat(s.highR()).isEqualTo(0.65);
  }

  @Test
  void splitsByKey() {
    List<ReplayResult> results =
        List.of(
            traded(1, "XAUTUSD", 1, 1, 1),
            traded(2, "BTCUSD", -1, -1, -1),
            other(3, ReplayOutcome.NOT_TRIGGERED));

    assertThat(MapReplaySummary.split(results, ReplayResult::symbol))
        .extracting(
            MapReplayReport.Split::key, MapReplayReport.Split::ideas, MapReplayReport.Split::trades)
        .containsExactly(
            org.assertj.core.groups.Tuple.tuple("BTCUSD", 1, 1),
            org.assertj.core.groups.Tuple.tuple("XAUTUSD", 2, 1));
  }

  private static ReplayResult traded(
      long id, String symbol, double tp1R, double planR, double points) {
    return new ReplayResult(
        id,
        symbol,
        "BREAKOUT",
        3,
        "FIRED",
        ReplayWindow.AS_LIVED,
        planR > 0 ? ReplayOutcome.WIN : ReplayOutcome.LOSS,
        100.0,
        null,
        null,
        tp1R,
        planR,
        points,
        points);
  }

  private static ReplayResult other(long id, ReplayOutcome outcome) {
    return new ReplayResult(
        id,
        "XAUTUSD",
        "BREAKOUT",
        3,
        "REPLACED",
        ReplayWindow.AS_LIVED,
        outcome,
        null,
        null,
        null,
        null,
        null,
        null,
        null);
  }
}
