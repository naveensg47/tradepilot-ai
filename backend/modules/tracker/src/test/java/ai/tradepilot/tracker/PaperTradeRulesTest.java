package ai.tradepilot.tracker;

import static ai.tradepilot.tracker.TrackerFixtures.SETTINGS;
import static ai.tradepilot.tracker.TrackerFixtures.at;
import static ai.tradepilot.tracker.TrackerFixtures.bd;
import static ai.tradepilot.tracker.TrackerFixtures.candle;
import static ai.tradepilot.tracker.TrackerFixtures.longSignal;
import static ai.tradepilot.tracker.TrackerFixtures.shortSignal;
import static org.assertj.core.api.Assertions.assertThat;

import ai.tradepilot.signal.decision.SignalStatus;
import ai.tradepilot.signal.decision.SignalTracking;
import java.time.Instant;
import org.junit.jupiter.api.Test;

/** Unit tests of the paper-trade rules: entry, stop, targets, expiry, time stop and replay. */
class PaperTradeRulesTest {

  @Test
  void staleReplayCannotStopAnEntryBeforeItActivated() {
    var active = live(longSignal(), "100", at(10)).signal();
    var older =
        PaperTradeRules.onPrice(active, bd("89"), at(5), PriceSource.CANDLE_REPLAY, SETTINGS);
    assertThat(older.signal()).isSameAs(active);
    assertThat(older.events()).isEmpty();
    assertThat(live(active, "89", at(11)).signal().tracking().status())
        .isEqualTo(SignalStatus.STOPPED);
  }

  /** Applies a live price. */
  private static PaperTradeRules.Progress live(TrackedSignal s, String price, Instant at) {
    return PaperTradeRules.onPrice(s, bd(price), at, PriceSource.LIVE, SETTINGS);
  }

  @Test
  void waitsAboveTheEntryThenActivatesAtTheEntryPrice() {
    var waiting = live(longSignal(), "101", at(5));
    assertThat(waiting.changed()).isFalse();
    assertThat(waiting.signal().tracking().status()).isEqualTo(SignalStatus.NEW);

    var active = live(waiting.signal(), "99.5", at(10));
    SignalTracking t = active.signal().tracking();
    assertThat(t.status()).isEqualTo(SignalStatus.ACTIVE);
    assertThat(t.activatedAt()).isEqualTo(at(10));
    assertThat(active.events())
        .singleElement()
        .satisfies(e -> {
          assertThat(e.type()).isEqualTo(SignalEventType.ACTIVATED);
          assertThat(e.price()).isEqualByComparingTo("100");
        });
    assertThat(t.maxAdverseR()).isEqualByComparingTo("-0.05");
  }

  @Test
  void keepsRToSixDecimalsSoPaperMoneyAndPointsDoNotDrift() {
    TrackedSignal s = live(longSignal(), "100", at(1)).signal();

    SignalTracking t = live(s, "96.6666666", at(5)).signal().tracking();

    // R09: a third of the 10-point risk is -0.333333R (it was -0.33 at two decimals).
    assertThat(t.maxAdverseR()).isEqualTo(bd("-0.333333"));
    assertThat(PaperTradeRules.r(s, bd("103.333335"))).isEqualTo(bd("0.333334"));
  }

  @Test
  void expiresWhenTheEntryIsNotReachedBeforeTheNextClose() {
    var expired = live(longSignal(), "105", at(61));
    SignalTracking t = expired.signal().tracking();
    assertThat(t.status()).isEqualTo(SignalStatus.EXPIRED);
    assertThat(t.closedAt()).isEqualTo(at(60));
    assertThat(t.resultR()).isEqualByComparingTo("0");
    assertThat(expired.events())
        .extracting(SignalEvent::type)
        .containsExactly(SignalEventType.EXPIRED);
  }

  @Test
  void recordsTargetsThenStopsAtMinusOneR() {
    TrackedSignal s = live(longSignal(), "100", at(1)).signal();
    var t1 = live(s, "112", at(30));
    assertThat(t1.events()).extracting(SignalEvent::type).containsExactly(SignalEventType.TARGET1);
    assertThat(t1.signal().tracking().bestTarget()).isEqualTo(1);

    var stopped = live(t1.signal(), "89", at(90));
    SignalTracking t = stopped.signal().tracking();
    assertThat(t.status()).isEqualTo(SignalStatus.STOPPED);
    assertThat(t.exitPrice()).isEqualByComparingTo("90");
    assertThat(t.resultR()).isEqualByComparingTo("-1.00");
    assertThat(t.bestTarget()).isEqualTo(1);
    assertThat(t.maxFavourableR()).isEqualByComparingTo("1.20");
    assertThat(t.maxAdverseR()).isEqualByComparingTo("-1.10");
  }

  @Test
  void aJumpThroughSeveralTargetsRecordsEachOneAndClosesAtTargetThree() {
    TrackedSignal s = live(shortSignal(), "100.5", at(1)).signal();
    var hit = live(s, "69", at(120));
    assertThat(hit.events())
        .extracting(SignalEvent::type)
        .containsExactly(SignalEventType.TARGET1, SignalEventType.TARGET2, SignalEventType.TARGET3);
    SignalTracking t = hit.signal().tracking();
    assertThat(t.status()).isEqualTo(SignalStatus.TARGET_HIT);
    assertThat(t.exitPrice()).isEqualByComparingTo("70");
    assertThat(t.resultR()).isEqualByComparingTo("3.00");
  }

  @Test
  void closesAtTheLastPriceAfterTheTimeStop() {
    TrackedSignal s = live(longSignal(), "100", at(1)).signal();
    var timedOut = live(s, "104", at(24 * 60 + 1));
    SignalTracking t = timedOut.signal().tracking();
    assertThat(t.status()).isEqualTo(SignalStatus.TIMED_OUT);
    assertThat(t.closedAt()).isEqualTo(at(24 * 60));
    assertThat(t.resultR()).isEqualByComparingTo("0.40");
  }

  @Test
  void ignoresPricesBeforeTheSignalAndAfterItClosed() {
    assertThat(live(longSignal(), "95", at(-5)).changed()).isFalse();
    TrackedSignal stopped = live(live(longSignal(), "100", at(1)).signal(), "80", at(2)).signal();
    assertThat(stopped.tracking().status()).isEqualTo(SignalStatus.STOPPED);
    assertThat(live(stopped, "200", at(3)).changed()).isFalse();
  }

  @Test
  void candleReplayAssumesTheStopCameFirstWhenBothWereTouched() {
    var replay =
        PaperTradeRules.onCandle(
            longSignal(), candle(0, "101", "131", "89", "120"), at(60), SETTINGS);
    assertThat(replay.events())
        .extracting(SignalEvent::type)
        .containsExactly(SignalEventType.ACTIVATED, SignalEventType.STOPPED);
    assertThat(replay.events()).allMatch(e -> e.source() == PriceSource.CANDLE_REPLAY);
    assertThat(replay.signal().tracking().status()).isEqualTo(SignalStatus.STOPPED);
  }

  @Test
  void candleReplayReachesTargetsWhenTheStopHolds() {
    var replay =
        PaperTradeRules.onCandle(
            longSignal(), candle(0, "101", "121", "99", "118"), at(60), SETTINGS);
    assertThat(replay.events())
        .extracting(SignalEvent::type)
        .containsExactly(
            SignalEventType.ACTIVATED, SignalEventType.TARGET1, SignalEventType.TARGET2);
    assertThat(replay.signal().tracking().status()).isEqualTo(SignalStatus.ACTIVE);
  }

  @Test
  void settingsRejectAnEntryWindowLongerThanTheHoldingTime() {
    org.assertj.core.api.Assertions.assertThatIllegalArgumentException()
        .isThrownBy(() -> new TrackerSettings(5, 3));
  }
}
