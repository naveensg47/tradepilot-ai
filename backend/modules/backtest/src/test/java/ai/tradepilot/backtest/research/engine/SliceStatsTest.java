package ai.tradepilot.backtest.research.engine;

import static org.assertj.core.api.Assertions.assertThat;

import ai.tradepilot.backtest.research.engine.SimulatedTrade.Exit;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The training cutoff: a trade still open at the cutoff counts in no training result (R12). */
class SliceStatsTest {

  private static final long CUTOFF = 10_000;

  @Test
  void aTradeClosedAfterTheCutoffIsLeftOutOfTraining() {
    List<SimulatedTrade> trades =
        List.of(
            trade(1_000, 2_000, 1.0),
            trade(3_000, 4_000, -1.0),
            // Entered before the cutoff, closed on unseen candles.
            trade(9_000, 12_000, 3.0));

    SliceStats training = SliceStats.of(trades, 0, CUTOFF, 1, CUTOFF);

    assertThat(training.trades()).isEqualTo(2);
    assertThat(training.totalR()).isEqualTo(0.0);
  }

  @Test
  void changingTheStraddlingTradesResultChangesNoTrainingNumber() {
    SliceStats a =
        SliceStats.of(
            List.of(trade(1_000, 2_000, 1.0), trade(9_000, 12_000, 3.0)), 0, CUTOFF, 1, CUTOFF);
    SliceStats b =
        SliceStats.of(
            List.of(trade(1_000, 2_000, 1.0), trade(9_000, 12_000, -1.0)), 0, CUTOFF, 1, CUTOFF);

    assertThat(b).isEqualTo(a);
  }

  @Test
  void aTradeClosingExactlyAtTheCutoffStillCounts() {
    assertThat(SliceStats.of(List.of(trade(9_000, CUTOFF, 1.0)), 0, CUTOFF, 1, CUTOFF).trades())
        .isEqualTo(1);
  }

  @Test
  void theFourArgumentFormStillCountsByEntryOnly() {
    assertThat(SliceStats.of(List.of(trade(9_000, 12_000, 3.0)), 0, CUTOFF, 1).trades())
        .isEqualTo(1);
  }

  private static SimulatedTrade trade(long entry, long exit, double r) {
    return new SimulatedTrade(1, entry, exit, 100, 100 + r, r, Exit.TARGET, 0);
  }
}
