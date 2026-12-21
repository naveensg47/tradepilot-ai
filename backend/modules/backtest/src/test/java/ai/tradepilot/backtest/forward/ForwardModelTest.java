package ai.tradepilot.backtest.forward;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import ai.tradepilot.backtest.forward.ForwardModel.*;
import ai.tradepilot.backtest.forward.ForwardReport.Observation;
import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Timeframe;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class ForwardModelTest {
  private static final String GOLD = "XAUTUSD";

  @Test
  void anInstrumentWithoutACostProfileIsRefusedNotScoredWithBitcoinFees() {
    assertThat(ForwardModel.supports(GOLD)).isTrue();
    assertThat(ForwardModel.supports("BTCUSD")).isTrue();
    assertThat(ForwardModel.supports("ETHUSD")).isFalse();
    assertThatThrownBy(() -> ForwardModel.costs("ETHUSD"))
        .isInstanceOf(IllegalArgumentException.class);
    assertThat(ForwardModel.costs("BTCUSD").takerRate()).isEqualTo(.0005);
    assertThat(ForwardModel.costs(GOLD).spreadPoints()).isEqualTo(.1);
  }

  @Test
  void settingsAcceptOnlyConfiguredInstrumentsThatCanBeScored() {
    var settings = new ForwardSettings(true, List.of(GOLD, "ETHUSD"));
    assertThat(settings.accepts(GOLD)).isTrue();
    assertThat(settings.accepts("BTCUSD")).isFalse();
    assertThat(settings.accepts("ETHUSD")).isFalse();
    assertThat(settings.accepts(null)).isFalse();
  }

  private static final Instant ENTRY = Instant.parse("2026-11-02T14:30:00Z");

  private Candle bar(int offset, int open, int hi, int low, int close) {
    return new Candle(
        GOLD,
        Timeframe.M5,
        ENTRY.plusSeconds(offset * 300L),
        BigDecimal.valueOf(open),
        BigDecimal.valueOf(hi),
        BigDecimal.valueOf(low),
        BigDecimal.valueOf(close),
        BigDecimal.ONE);
  }

  private List<Candle> history() {
    List<Candle> bars = new ArrayList<>();
    for (int i = -289; i < -2; i++) bars.add(bar(i, 100, 104, 96, 100));
    bars.add(bar(-2, 97, 101, 95, 100));
    return bars;
  }

  private List<Candle> path() {
    List<Candle> bars = new ArrayList<>();
    for (int i = -1; i < 12; i++) bars.add(bar(i, 100, 104, 96, 103));
    return bars;
  }

  private Snapshot snapshot(Integer ai, Advice plan) {
    return ForwardModel.predict(
        GOLD, ENTRY, history(), new Read(1L, "RANGING", "SIGNAL", ai, plan), null);
  }

  @Test
  void neverReadsTheConfirmationBarDuringPrediction() {
    var previous = history();
    previous.add(bar(-1, 105, 120, 90, 99));
    assertThatThrownBy(() ->
            ForwardModel.predict(
                GOLD, ENTRY, previous, new Read(null, "UNKNOWN", "UNREAD", null, null), null))
        .isInstanceOf(IllegalArgumentException.class);
    var s = snapshot(null, null);
    assertThat(s.sweep()).isEqualTo(1);
    assertThat(s.session()).isEqualTo("NEW_YORK");
    assertThat(s.up()).isEqualTo(4);
    var o = ForwardModel.score(GOLD, s, path());
    assertThat(o.ai()).isNull();
    assertThat(o.veto()).isNull();
    assertThat(o.technical().stressed()).isLessThan(o.technical().net());
    assertThat(ForwardModel.score(GOLD, s, path().subList(1, 13)).gap()).isTrue();
  }

  @Test
  void distinguishesDeclineOppositionAndAdvice() {
    var decline = ForwardModel.score(GOLD, snapshot(0, null), path());
    assertThat(decline.ai().side()).isZero();
    assertThat(decline.veto().side()).isZero();
    var oppose = ForwardModel.score(GOLD, snapshot(-1, null), path());
    assertThat(oppose.ai().net()).isNegative();
    assertThat(oppose.advisory()).isEqualTo(oppose.technical());
    var advice = ForwardModel.score(GOLD, snapshot(1, new Advice(98, 102, null, null, 0)), path());
    assertThat(advice.advisory().net()).isLessThan(-2);
    assertThat(advice.veto()).isEqualTo(advice.technical());
  }

  @Test
  void triggerNeedsANextOpenBeforeExpiry() {
    var s =
        ForwardModel.predict(
            GOLD,
            ENTRY,
            history(),
            new Read(1L, "RANGING", "SKIPPED", 0, null),
            new Advice(90, 110, 102., 100., ENTRY.getEpochSecond() + 300));
    assertThat(ForwardModel.score(GOLD, s, path()).advisory().side()).isZero();
  }

  @Test
  void breakoutFailureIsMeasuredOnFirstUnseenClose() {
    var bars = history();
    bars.set(287, bar(-2, 103, 110, 100, 105));
    var s =
        ForwardModel.predict(GOLD, ENTRY, bars, new Read(1L, "RANGING", "SKIPPED", 1, null), null);
    assertThat(s.fragile()).isTrue();
    var p = path();
    p.set(1, bar(0, 105, 108, 104, 107));
    assertThat(ForwardModel.score(GOLD, s, p).failed()).isTrue();
  }

  @Test
  void missingAndPendingNeverEnterPairedMeans() {
    var s = snapshot(0, null);
    var rows =
        List.of(
            new Observation(1L, s, null),
            new Observation(2L, s, ForwardModel.score(GOLD, s, path())),
            new Observation(3L, s, ForwardModel.score(GOLD, s, List.of())));
    var group = ForwardReport.aggregate("overall", "All", rows, 1, 1, ENTRY.getEpochSecond());
    assertThat(group.paired()).isOne();
    assertThat(group.pending()).isOne();
    assertThat(group.gaps()).isOne();
    assertThat(group.roles().get(1).review()).isEqualTo("GAPS");
    assertThat(group.roles().getFirst().mean()).isPositive();
  }

  @Test
  void auditSeparatesSilenceFromRefusalAndCountsOnlyMaturePairs() {
    var no = snapshot(null, null);
    var flat = snapshot(0, null);
    var opposite = snapshot(-1, null);
    var rows =
        List.of(
            new Observation(null, no, null),
            new Observation(1L, flat, ForwardModel.score(GOLD, flat, path())),
            new Observation(2L, opposite, ForwardModel.score(GOLD, opposite, path())));
    var a = ForwardAudit.summarize(rows, no.entry() + 7200, false);
    assertThat(a.missingSlots()).isNull();
    assertThat(a.overdue()).isOne();
    assertThat(a.absent()).isOne();
    assertThat(a.declines()).isOne();
    assertThat(a.directional()).isOne();
    assertThat(a.comparisons())
        .extracting(ForwardAudit.Comparison::kind)
        .containsExactly("DECLINED", "OPPOSED");
    var decline = a.comparisons().getFirst();
    assertThat(decline.delta()).isEqualTo(-decline.technicalMean());
    assertThat(decline.aiMean()).isZero();
  }

  @Test
  void onlyEndedSlotsSinceFirstCaptureAreCounted() {
    var f = snapshot(null, null);
    var rows = List.of(new Observation(null, f, null));
    assertThat(ForwardAudit.summarize(rows, f.entry() - 1, true).missingSlots()).isZero();
    assertThat(ForwardAudit.summarize(rows, f.entry() + 899, true).missingSlots()).isEqualTo(2);
    assertThat(ForwardAudit.summarize(List.of(), f.entry(), true).missingSlots()).isNull();
  }

  private Snapshot later(int offset, Integer ai) {
    var candles =
        history().stream()
            .map(b ->
                new Candle(
                    GOLD,
                    Timeframe.M5,
                    b.openTime().plusSeconds(offset * 300L),
                    b.open(),
                    b.high(),
                    b.low(),
                    b.close(),
                    BigDecimal.ONE))
            .toList();
    return ForwardModel.predict(
        GOLD,
        ENTRY.plusSeconds(offset * 300L),
        candles,
        new Read(2L, "RANGING", "SIGNAL", ai, null, 4),
        null);
  }

  @Test
  void laterReadCannotRescueInvalidationOrFillAcrossMissingEvidence() {
    var s = snapshot(0, null);
    var bars = path();
    var a = ForwardModel.score(GOLD, s, bars, List.of(later(1, 1)));
    assertThat(a.recheck().state()).isEqualTo("ALIGNED");
    assertThat(a.recheck().slots()).isOne();
    assertThat(a.ai().side()).isZero();
    assertThat(ForwardModel.score(GOLD, s, bars, List.of(later(2, 1))).recheck().result()).isNull();
    assertThat(ForwardModel.score(GOLD, s, bars, List.of(later(1, -1))).recheck().state())
        .isEqualTo("OPPOSED");
    bars.set(1, bar(0, 100, 111, 96, 103));
    assertThat(ForwardModel.score(GOLD, s, bars, List.of(later(1, 1))).recheck().state())
        .isEqualTo("SPENT");
    bars.set(1, bar(0, 100, 105, 95, 103));
    assertThat(ForwardModel.score(GOLD, s, bars, List.of(later(1, 1))).recheck().state())
        .isEqualTo("INVALIDATED");
  }

  @Test
  void calibrationUsesOnlyDirectionalReadsAndSeparatesGaps() {
    var direct = later(0, 1);
    var s = snapshot(0, null);
    var scored =
        ForwardModel.score(
            GOLD, s, path(), List.of(later(1, null), later(2, null), later(3, null)));
    assertThat(scored.recheck().state()).isEqualTo("UNREAD");
    var study =
        AiStudy.summarize(
            List.of(
                new Observation(2L, direct, ForwardModel.score(GOLD, direct, path())),
                new Observation(3L, s, scored),
                new Observation(4L, s, ForwardModel.score(GOLD, s, path()))));
    assertThat(study.bands()).hasSize(1);
    assertThat(study.bands().getFirst().rating()).isEqualTo(4);
    assertThat(study.comparable()).isOne();
    assertThat(study.delayed()).isZero();
    assertThat(study.states()).containsEntry("GAP", 1);
  }

  @Test
  void shortRecheckUsesOnlyOpenOfFillBarForAdmission() {
    var bars = history();
    bars.set(bars.size() - 1, bar(-2, 103, 105, 99, 100));
    var shortSignal =
        ForwardModel.predict(GOLD, ENTRY, bars, new Read(1L, "RANGING", "SKIPPED", 0, null), null);
    assertThat(shortSignal.sweep()).isEqualTo(-1);
    var path = path();
    path.set(2, bar(1, 101, 109, 92, 97));
    var result = ForwardModel.score(GOLD, shortSignal, path, List.of(later(1, -1)));
    assertThat(result.recheck().state()).isEqualTo("ALIGNED");
    assertThat(result.recheck().result().side()).isEqualTo(-1);
    path.set(2, bar(1, 105, 109, 92, 97));
    assertThat(ForwardModel.score(GOLD, shortSignal, path, List.of(later(1, -1))).recheck().state())
        .isEqualTo("INVALIDATED");
  }

  private Observation point(long entry, double gain) {
    var s =
        new Snapshot(
            1, entry, "London", "RANGING", "SIGNAL", null, 1, 0, 0, 100, 90, 90, false, 12., 12., 1,
            10, 1, null, null);
    var r = new Result(1, gain, gain - 1);
    return new Observation(1L, s, new Outcome(false, null, false, r, null, null, r, r, null, null));
  }

  @Test
  void rollingUsesMatureSeparatedWindowsAndNeverInventsAi() {
    long now = ENTRY.getEpochSecond();
    var w = RollingReview.calculate(List.of(), now, 7);
    List<Observation> rows = new ArrayList<>();
    for (int i = 0; i < 30; i++) {
      rows.add(point(w.start() + 300 * i, 2));
      rows.add(point(w.split() + 300 * i, -1));
    }
    rows.add(point(w.end(), 100));
    rows.add(point(w.split() - 3600, 100));
    var review = RollingReview.calculate(rows, now, 7);
    assertThat(review.priorResolved()).isEqualTo(30);
    assertThat(review.recentResolved()).isEqualTo(30);
    assertThat(review.comparisons()).noneMatch(c -> c.role().equals("AI"));
    var tech =
        review.comparisons().stream()
            .filter(c -> c.role().equals("Technical") && c.regime().equals("RANGING"))
            .findFirst()
            .orElseThrow();
    assertThat(tech.state()).isEqualTo("DECLINING");
    assertThat(tech.prior().wins()).isEqualTo(30);
    assertThat(tech.recent().stressed()).isEqualTo(-2);
    rows.remove(0);
    assertThat(RollingReview.calculate(rows, now, 7).comparisons())
        .allMatch(c -> c.state().equals("SPARSE"));
  }
}
