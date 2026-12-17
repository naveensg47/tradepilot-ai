package ai.tradepilot.backtest.research.engine;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import ai.tradepilot.analysis.regime.MarketRegime;
import ai.tradepilot.backtest.research.regime.RegimeLabeller;
import ai.tradepilot.backtest.research.regime.RegimeLabels;
import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Timeframe;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class PairedReplayTest {
  @Test
  void noSwitchUntilStableAndNoTradingAgainstTrend() {
    byte up = RegimeLabels.code(MarketRegime.TRENDING_UP),
        down = RegimeLabels.code(MarketRegime.TRENDING_DOWN),
        range = RegimeLabels.code(MarketRegime.RANGING),
        shock = RegimeLabels.code(MarketRegime.CHAOTIC);
    byte[] labels = {0, up, up, up, down, down, range, range, shock, shock};
    assertThat(
            PairedReplay.select(
                new byte[] {1, 1, 1, -1, -1, -1, 1, 1, 1, 1},
                new byte[] {1, 1, 1, 1, 1, 1, -1, -1, 1, 1},
                labels,
                2))
        .containsExactly(0, 0, 1, 0, 0, -1, 0, -1, 0, 0);
  }

  private Candle candle(int i) {
    BigDecimal p = BigDecimal.valueOf(1000 + i);
    return new Candle(
        "TEST",
        Timeframe.M5,
        Instant.ofEpochSecond(300L * i),
        p,
        p.add(BigDecimal.TEN),
        p.subtract(BigDecimal.TEN),
        p.add(BigDecimal.ONE),
        BigDecimal.ONE);
  }

  private PairedReplay.Result run(List<Candle> history, RegimeLabeller labeller) {
    return PairedReplay.compare(
        "TEST",
        history,
        new PairedReplay.Window(
            Instant.EPOCH, Instant.ofEpochSecond(300 * 80), Instant.ofEpochSecond(300 * 100), 3, 1),
        labeller,
        new ExitPlan(15, 5, 0, 4),
        new CostModel(0, 0, 0, 0),
        new TradingRules(100, 10, 4, 0, ZoneOffset.UTC, false));
  }

  @Test
  void sealsWindowAndRejectsMissingOrDuplicateBars() {
    var history = new ArrayList<Candle>();
    for (int i = 0; i < 100; i++) history.add(candle(i));
    var labeller = mock(RegimeLabeller.class);
    var labels = new byte[100];
    java.util.Arrays.fill(labels, RegimeLabels.code(MarketRegime.TRENDING_UP));
    when(labeller.label(Timeframe.M5, List.copyOf(history))).thenReturn(labels);
    var original = run(history, labeller);
    assertThat(original.reference().stats().trades()).isPositive();
    assertThat(original.challenger().stats()).isEqualTo(original.reference().stats());
    history.add(candle(100));
    assertThat(run(history, labeller)).isEqualTo(original);
    history.remove(85);
    assertThatThrownBy(() -> run(history, labeller)).isInstanceOf(IllegalArgumentException.class);
    history.add(85, candle(84));
    assertThatThrownBy(() -> run(history, labeller)).isInstanceOf(IllegalArgumentException.class);
  }
}
