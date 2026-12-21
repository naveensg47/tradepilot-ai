package ai.tradepilot.backtest.forward;

import static org.assertj.core.api.Assertions.assertThat;

import ai.tradepilot.backtest.forward.ForwardModel.*;
import java.time.Instant;
import java.util.*;
import org.junit.jupiter.api.Test;

class AdaptiveReviewTest {
  private AdaptiveReview.Entry sample(long t, String regime, double net) {
    var f =
        new Snapshot(
            1, t, "London", regime, "SIGNAL", 1, 1, 0, 0, 100, 90, 90, false, 12., 12., 1, 10, 1,
            null, null);
    var r = new Result(1, net, net - 1);
    var o = new Outcome(false, null, false, r, null, null, r, null, null, null);
    var pick = ShadowSelection.select(f, List.of(new ShadowSelection.History("SWEEP", 1, 31, 1)));
    return new AdaptiveReview.Entry(
        t,
        Instant.ofEpochSecond(t + 3601),
        new ShadowReview.Input(new ForwardReport.Observation(null, f, o), pick));
  }

  private AdaptiveReview run(List<AdaptiveReview.Entry> rows) {
    return AdaptiveReview.build(
        rows,
        List.of(new AdaptiveReview.Signal(4500, -2, -3), new AdaptiveReview.Signal(4800, 5, 4)),
        new RollingReview(0, 4500, 5400, 3, 0, 0, List.of()),
        Instant.ofEpochSecond(10000),
        1,
        1,
        new ForwardReport.Health(9900L, null, null, 0, 0, 0, 0, 0, 0));
  }

  @Test
  void freezesBeforeFirstCaptureAndLeavesUnseenRegimesUnchanged() {
    var result =
        run(
            List.of(
                sample(0, "A", -3),
                sample(300, "A", -2),
                sample(600, "A", 200),
                sample(4500, "A", -2),
                sample(4800, "B", 5),
                sample(5100, "A", 1)));
    assertThat(result.prior()).isEqualTo(2);
    assertThat(result.rules().getFirst().pause()).isTrue();
    assertThat(result.rules().getLast().pause()).isFalse();
    assertThat(result.recent().changed()).isEqualTo(2);
    assertThat(result.recent().original()).isEqualTo(4);
    assertThat(result.recent().filtered()).isEqualTo(5);
    assertThat(result.hourly().pairs()).isOne();
    assertThat(result.paper().matched()).isEqualTo(2);
    assertThat(result.paper().retained()).isOne();
    assertThat(result.paper().filteredR()).isEqualTo(2.5);
    assertThat(result.blockers()).containsExactly("Hourly comparison");
  }

  @Test
  void lateOutcomesCannotInfluenceRuleOrSupplyCoverage() {
    var row = sample(0, "A", -4);
    var result =
        run(
            List.of(
                new AdaptiveReview.Entry(0, Instant.ofEpochSecond(4200, 1), row.input()),
                sample(300, "A", 2),
                sample(4500, "A", -5)));
    assertThat(result.prior()).isOne();
    assertThat(result.recent().changed()).isZero();
    assertThat(result.blockers())
        .contains("Incomplete or late evidence", "Private paper comparison");
  }

  @Test
  void firstFailureCanHideSparseHistoryEvenBeforeResolution() {
    var e = sample(0, "A", -1);
    var f = e.input().row().forecast();
    var pick = ShadowSelection.select(f, List.of(new ShadowSelection.History("SWEEP", 1, 3, 1)));
    var pending =
        new AdaptiveReview.Entry(
            0, null, new ShadowReview.Input(new ForwardReport.Observation(null, f, null), pick));
    var review = run(List.of(pending));
    assertThat(review.supply().thin()).isOne();
    assertThat(review.supply().reasons()).containsEntry("SPARSE", 1);
    assertThat(review.supply().maximum()).isEqualTo(3);
    assertThat(review.prior()).isZero();
    assertThat(review.paper().originalR()).isNull();
  }
}
