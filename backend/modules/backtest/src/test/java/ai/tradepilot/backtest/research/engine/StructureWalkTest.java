package ai.tradepilot.backtest.research.engine;

import static org.assertj.core.api.Assertions.assertThat;

import ai.tradepilot.analysis.setup.Bars;
import ai.tradepilot.analysis.setup.IndicatorCache;
import ai.tradepilot.common.domain.Timeframe;
import java.util.Arrays;
import java.util.Map;
import org.junit.jupiter.api.Test;

class StructureWalkTest {
  final double[] o = new double[60], h = new double[60], l = new double[60], c = new double[60];

  StructureWalkTest() {
    Arrays.fill(o, 100);
    Arrays.fill(h, 102);
    Arrays.fill(l, 98);
    Arrays.fill(c, 100);
  }

  byte side(StructuralSignals.Family family) {
    long[] times = new long[60];
    for (int i = 0; i < 60; i++) times[i] = 300L * i;
    var b = new Bars("TEST", Timeframe.M5, times, o, h, l, c);
    return StructuralSignals.generate(b, new IndicatorCache(b), family)[50];
  }

  @Test
  void failureUsesRangeBeforeBreak() {
    h[49] = 105;
    c[49] = 104;
    o[50] = 101;
    c[50] = 99;
    assertThat(side(StructuralSignals.Family.FAILURE)).isEqualTo((byte) -1);
    c[49] = 102;
    assertThat(side(StructuralSignals.Family.FAILURE)).isZero();
  }

  @Test
  void reclaimIgnoresFutureAndRejectsDoubleSweep() {
    l[50] = 96;
    c[50] = 101;
    assertThat(side(StructuralSignals.Family.RECLAIM)).isOne();
    h[51] = 999;
    assertThat(side(StructuralSignals.Family.RECLAIM)).isOne();
    h[50] = 103;
    assertThat(side(StructuralSignals.Family.RECLAIM)).isZero();
  }

  @Test
  void continuationNeedsInsideBar() {
    h[50] = 104;
    c[50] = 103;
    c[49] = 101;
    assertThat(side(StructuralSignals.Family.CONTINUATION)).isOne();
    l[49] = 97;
    assertThat(side(StructuralSignals.Family.CONTINUATION)).isZero();
  }

  @Test
  void windowsMirrorAndExcludeWick() {
    var p = new ExitPlan(8, 10, 0, 12);
    for (int d : new int[] {1, -1}) {
      var w = StructuralSignals.interval(d, 100, 100 - 4 * d, p, 1, .5);
      assertThat(w.contains(100 - 4 * d)).isFalse();
      assertThat(w.contains(100 + 2 * d)).isTrue();
      assertThat(w.contains(100 + 2.5 * d)).isFalse();
      assertThat(StructuralSignals.interval(d, 100, 100 - 4 * d, p, 10, .5).contains(100))
          .isFalse();
    }
  }

  StructureWalk.Arm arm(int n, double net) {
    return new StructureWalk.Arm(
        n, n, StructureWalk.FLAT.normal(), new StructureWalk.Score(n, net, 0));
  }

  @Test
  void selectionNeedsBothMonthsAndSufficientEvidence() {
    var a = Map.of("A", arm(15, 1), "B", arm(15, -1), "C", arm(14, 5), "BENCHMARK", arm(30, 100));
    var b = Map.of("A", arm(15, 1), "B", arm(15, 5), "C", arm(15, 5), "BENCHMARK", arm(30, 100));
    assertThat(StructureWalk.choose(a, b, true)).isEqualTo("A");
    assertThat(StructureWalk.choose(a, b, false)).isEqualTo("B");
    assertThat(StructureWalk.choose(Map.of(), a, false)).isEqualTo("FLAT");
    assertThat(StructureWalk.choose(Map.of("B", a.get("B")), b, true)).isEqualTo("FLAT");
  }
}
