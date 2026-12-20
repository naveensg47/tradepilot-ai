package ai.tradepilot.backtest.forward;

import static org.assertj.core.api.Assertions.assertThat;

import ai.tradepilot.backtest.forward.ForwardModel.*;
import ai.tradepilot.backtest.forward.ShadowSelection.History;
import java.util.*;
import org.junit.jupiter.api.Test;

class ShadowSelectionTest {
  private Snapshot snapshot(long t, Integer ai, double room) {
    return new Snapshot(
        1, t, "London", "TREND", "SIGNAL", ai, 1, 1, 0, 100, 90, 90, false, room, 12., 1, 10, 1,
        null, null);
  }

  private final List<History> history =
      List.of(
          new History("SWEEP", 1, 30, 2),
          new History("BREAKOUT", 1, 30, 3),
          new History("RECHECK", 1, 30, 4));

  @Test
  void ranksOnlyAffordableAndSupportedCandidates() {
    assertThat(ShadowSelection.select(snapshot(1, 1, 11), history).choice()).isEqualTo("BREAKOUT");
    assertThat(ShadowSelection.select(snapshot(1, 1, 10.99), history).choice()).isEqualTo("PASS");
    assertThat(ShadowSelection.select(snapshot(1, -1, 12), history).choice()).isEqualTo("PASS");
    assertThat(
            ShadowSelection.select(snapshot(1, null, 12), List.of(new History("SWEEP", 1, 29, 4)))
                .choice())
        .isEqualTo("PASS");
    assertThat(ShadowSelection.select(snapshot(1, 0, 12), history).expires()).isEqualTo(901);
  }

  private ShadowReview.Input input(long t, Integer ai) {
    var f = snapshot(t, ai, 12);
    var a = new Result(1, -1, -2);
    var b = new Result(1, 4, 3);
    var o = new Outcome(false, null, false, a, null, null, a, b, null, new Recheck("GAP", 1, null));
    return new ShadowReview.Input(
        new ForwardReport.Observation(null, f, o), ShadowSelection.select(f, history));
  }

  @Test
  void separatesHourlyAndFullCoverageAndBlocksMissingRechecks() {
    var w = new RollingReview(0, 4200, 4800, 2, 2, 2, List.of());
    var paper = new ShadowReview.Paper(3, 2, -1., 1., 0.5);
    var rows = new ArrayList<>(List.of(input(0, 1), input(300, 1), input(4200, 1), input(4500, 1)));
    var review = ShadowReview.build(rows, w, 9000, 1, 1, paper);
    assertThat(review.trials()).extracting(ShadowReview.Trial::pairs).containsExactly(2, 2, 1, 1);
    assertThat(review.recommendation()).isEqualTo("REQUEST_SEALED_STUDY");
    assertThat(ShadowReview.build(rows, w, 9000, 2, 1, paper).recommendation())
        .isEqualTo("COLLECT");
    rows.set(0, input(0, 0));
    assertThat(ShadowReview.build(rows, w, 9000, 1, 1, paper).gaps()).isOne();
    rows.remove(0);
    assertThat(ShadowReview.build(rows, w, 9000, 1, 1, paper).recommendation())
        .isEqualTo("RESTORE_COVERAGE");
  }
}
