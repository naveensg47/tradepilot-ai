package ai.tradepilot.backtest.aitest;

import static ai.tradepilot.analysis.setup.TestBars.bar;
import static ai.tradepilot.analysis.setup.TestBars.flat;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import ai.tradepilot.analysis.setup.Bars;
import ai.tradepilot.analysis.setup.TestBars;
import ai.tradepilot.backtest.aitest.TradeFollower.End;
import ai.tradepilot.backtest.research.engine.CostModel;
import java.time.Duration;
import org.junit.jupiter.api.Test;

/** Trades are followed carefully: doubt goes against the AI, costs always come off (ADR-0137). */
class TradeFollowerTest {

  private static final CostModel FREE = new CostModel(0, 0, 0, 0);

  @Test
  void countsTheStopWhenOneCandleHoldsBoth() {
    Bars bars = TestBars.of(flat(100), bar(100, 111, 89, 100));

    assertThat(follow(bars, FREE, 1, false).end()).isEqualTo(End.STOP);
    assertThat(follow(bars, FREE, -1, false).end()).isEqualTo(End.STOP);
  }

  @Test
  void aTargetInTheCandleOfAWaitingEntryDoesNotCount() {
    Bars bars = TestBars.of(bar(100, 111, 99, 100), flat(100), bar(100, 111, 99, 110));

    assertThat(follow(bars, FREE, 1, false)).isEqualTo(new TradeFollower.Result(End.TARGET, 1));
    Bars never = TestBars.of(bar(100, 111, 99, 100), flat(100));
    assertThat(follow(never, FREE, 1, true)).as("no end within the candles").isNull();
  }

  @Test
  void aGapPastTheStopCostsMoreThanTheStop() {
    Bars bars = TestBars.of(flat(100), bar(85, 86, 84, 85));

    assertThat(follow(bars, FREE, 1, false).netR()).isEqualTo(-1.5);
  }

  @Test
  void costsComeOffAndTimeEndsATrade() {
    CostModel costs = new CostModel(0, 0.001, 0, 0.5, 1, 0, 0, null);
    Bars bars = TestBars.of(flat(100), bar(100, 104, 100, 104), flat(104));

    TradeFollower.Result r =
        new TradeFollower(bars, costs, Duration.ofMinutes(30)).follow(0, 1, 100, 10, 10, false, 5);

    assertThat(r.end()).isEqualTo(End.TIME);
    // 4 points, less 0.1 + 0.104 in fees and 1 + 1 for spread and slippage.
    assertThat(r.netR()).isCloseTo((4 - 0.204 - 2) / 10, within(1e-9));
  }

  private static TradeFollower.Result follow(Bars bars, CostModel costs, int sign, boolean inside) {
    return new TradeFollower(bars, costs, Duration.ofHours(48))
        .follow(0, sign, 100, 10, 10, inside, 5);
  }
}
