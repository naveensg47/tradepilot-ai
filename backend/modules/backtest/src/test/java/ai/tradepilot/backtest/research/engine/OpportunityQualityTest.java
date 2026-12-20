package ai.tradepilot.backtest.research.engine;

import static org.assertj.core.api.Assertions.assertThat;

import ai.tradepilot.analysis.setup.Bars;
import ai.tradepilot.common.domain.Timeframe;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class OpportunityQualityTest {
  final double[] o = new double[300], h = new double[300], l = new double[300], c = new double[300];

  Bars bars() {
    long[] time = new long[300];
    for (int i = 0; i < 300; i++) time[i] = 300L * i;
    return new Bars("TEST", Timeframe.M5, time, o, h, l, c);
  }

  @Test
  void sweepRequiresSingleEdgeAndQuarterClose() {
    h[3] = 104;
    l[3] = 96;
    c[3] = 102;
    assertThat(OpportunityQuality.strongSweep(bars(), 3, 1, 97, 104)).isTrue();
    assertThat(OpportunityQuality.strongSweep(bars(), 3, 1, 97, 103)).isFalse();
    c[3] = 98;
    assertThat(OpportunityQuality.strongSweep(bars(), 3, -1, 96, 103)).isTrue();
    c[0] = 101;
    assertThat(OpportunityQuality.momentum(bars(), 3, -1, 3)).isTrue();
    assertThat(OpportunityQuality.momentum(bars(), 3, 1, 3)).isFalse();
  }

  @Test
  void directionalMedianIgnoresFutureAndOutliers() {
    for (int i = 0; i < 300; i++) {
      o[i] = 100;
      h[i] = 105;
      l[i] = 98;
    }
    h[288] = 999;
    h[0] = 888;
    l[299] = 1;
    assertThat(OpportunityQuality.movement(bars(), 288, 1)).isEqualTo(5);
    assertThat(OpportunityQuality.movement(bars(), 288, -1)).isEqualTo(2);
    assertThat(OpportunityQuality.movement(bars(), 287, 1)).isNaN();
  }

  @Test
  void transitionUsesOnlyCompletedRegimes() {
    byte[] labels = {0, 1, 1, 1, 1, 2};
    assertThat(OpportunityQuality.structure(labels, 3)).isEqualTo("UNKNOWN");
    assertThat(OpportunityQuality.structure(labels, 4)).isEqualTo("STABLE");
    assertThat(OpportunityQuality.structure(labels, 5)).isEqualTo("TRANSITION");
  }

  @Test
  void sessionTracksLocalClocksAcrossDst() {
    assertThat(OpportunityQuality.session(Instant.parse("2026-10-20T07:00:00Z")))
        .isEqualTo("LONDON");
    assertThat(OpportunityQuality.session(Instant.parse("2026-11-20T07:00:00Z")))
        .isEqualTo("OTHER");
    assertThat(OpportunityQuality.session(Instant.parse("2026-11-20T14:30:00Z")))
        .isEqualTo("NEW_YORK");
    assertThat(OpportunityQuality.session(Instant.parse("2026-11-20T16:30:00Z")))
        .isEqualTo("OTHER");
    assertThat(OpportunityQuality.session(Instant.parse("2026-11-20T00:00:00Z")))
        .isEqualTo("TOKYO");
  }

  @Test
  void skipsStayInDenominatorButCensoredPairsDoNot() {
    var a = new BreakoutHold();
    a.score(-1, false, Optional.empty());
    a.score(1, true, Optional.empty());
    a.score(
        1,
        true,
        Optional.of(new SimulatedTrade(1, 0, 300, 1, 2, 1, SimulatedTrade.Exit.END_OF_DATA, 0)));
    a.score(
        1, true, Optional.of(new SimulatedTrade(1, 0, 300, 1, 2, .5, SimulatedTrade.Exit.TIME, 0)));
    assertThat(a.csv()).isEqualTo("2,1,1,1,1,0.0000000,0.2500000,0.5000000,1.0000000,-1.0000000");
  }
}
