package ai.tradepilot.backtest.forward;

import static org.assertj.core.api.Assertions.assertThat;

import ai.tradepilot.backtest.forward.RecoveryReplay.Bar;
import ai.tradepilot.backtest.forward.RecoveryReplay.Watch;
import java.util.*;
import org.junit.jupiter.api.Test;

class RecoveryReplayTest {
  private final Watch watch = new Watch(1, 900, "NO_SETUP", "RANGING", -1, 10, 4, 1);

  private List<Bar> bars() {
    var b = new ArrayList<Bar>();
    for (int i = 0; i < 17; i++) b.add(new Bar(i * 300L, 3002, 3004, 3001.5, 3003));
    for (int i = 0; i < 3; i++) b.set(i, new Bar(i * 300L, 2999, 3000, 2998, 2999));
    b.set(3, new Bar(900, 2999, 3003, 2998, 3002));
    return b;
  }

  private RecoveryReplay.Trial run(List<Bar> b) {
    return RecoveryReplay.replay(watch, b, ForwardModel.costs("XAUTUSD"));
  }

  @Test
  void shadowEntryUsesRevisedLevelsAndRejectsInsufficientRoomAfterCosts() {
    var tracking = run(bars().subList(0, 6));
    assertThat(tracking.price()).isEqualTo(3002);
    assertThat(tracking.stop()).isEqualTo(2999);
    assertThat(tracking.level() + tracking.side() * tracking.watch().target()).isEqualTo(3010);
    var expensive = new Watch(1, 900, "NO_SETUP", "RANGING", -1, 10, 4, 5);
    var veto = RecoveryReplay.replay(expensive, bars(), ForwardModel.costs("XAUTUSD"));
    assertThat(veto.state()).isEqualTo("COST_OR_LATE");
    assertThat(veto.entry()).isNull();
    assertThat(veto.net()).isNull();
  }

  @Test
  void breakOnLastEligibleBarStillNeedsAFullConfirmation() {
    var path = bars();
    for (int i = 3; i < 5; i++) path.set(i, new Bar(i * 300L, 2999, 3000, 2998, 2999));
    assertThat(run(path.subList(0, 7)).state()).isEqualTo("CONFIRMING");
    var confirmed = run(path.subList(0, 8));
    assertThat(confirmed.entry()).isEqualTo(2100);
    assertThat(confirmed.net()).isNull();
  }

  @Test
  void confirmsBeforeEntryAndDoesNotPeek() {
    var b = bars();
    assertThat(run(b.subList(0, 3)).state()).isEqualTo("WATCHING");
    assertThat(run(b.subList(0, 5)).state()).isEqualTo("CONFIRMING");
    var tracking = run(b.subList(0, 6));
    assertThat(tracking.entry()).isEqualTo(1500);
    assertThat(tracking.net()).isNull();
    b.set(6, new Bar(1800, 3003, 3012, 3002, 3010));
    var score = run(b);
    assertThat(score.side()).isEqualTo(1);
    assertThat(score.entry()).isEqualTo(tracking.entry());
    assertThat(score.net()).isPositive();
    assertThat(score.stressed()).isLessThan(score.net());
    b.set(6, new Bar(1800, 3003, 3012, 2990, 3010));
    assertThat(run(b).net()).isNegative();
  }

  @Test
  void dropsGapsFalseBreaksAndChases() {
    var b = bars();
    b.remove(7);
    assertThat(run(b).state()).isEqualTo("GAP");
    b = bars();
    b.set(4, new Bar(1200, 3001, 3001, 2998, 2999));
    assertThat(run(b).state()).isEqualTo("FAILED_BREAK");
    b = bars();
    b.set(4, new Bar(1200, 3001, 3011, 3000, 3002));
    assertThat(run(b).state()).isEqualTo("SPENT");
    b = bars();
    b.set(5, new Bar(1500, 3008, 3009, 3001, 3003));
    assertThat(run(b).state()).isEqualTo("COST_OR_LATE");
    b = bars();
    for (int i = 3; i <= 5; i++) b.set(i, new Bar(i * 300L, 2999, 3000, 2998, 2999));
    assertThat(run(b).state()).isEqualTo("EXPIRED");
  }

  @Test
  void symmetricShortAndInstrumentCosts() {
    var b = bars();
    for (int i = 3; i < b.size(); i++) {
      var v = b.get(i);
      b.set(
          i, new Bar(v.time(), 5998 - v.open(), 5998 - v.low(), 5998 - v.high(), 5998 - v.close()));
    }
    assertThat(run(b).side()).isEqualTo(-1);
    assertThat(run(b).state()).isEqualTo("SCORED");
    assertThat(RecoveryReplay.replay(watch, b, ForwardModel.costs("BTCUSD")).state())
        .isEqualTo("COST_OR_LATE");
  }

  @Test
  void coverageFollowsTheEffectiveStyle() {
    var change = java.time.Instant.ofEpochSecond(900);
    assertThat(AuditSchedule.boundary(ai.tradepilot.common.domain.Timeframe.M15, null))
        .isEqualTo(Long.MAX_VALUE);
    assertThat(AuditSchedule.boundary(ai.tradepilot.common.domain.Timeframe.M5, change))
        .isEqualTo(900);
    assertThat(AuditSchedule.boundary(ai.tradepilot.common.domain.Timeframe.M5, null))
        .isEqualTo(Long.MIN_VALUE);
  }
}
