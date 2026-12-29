package ai.tradepilot.tracker;

import static ai.tradepilot.tracker.TrackerFixtures.SETTINGS;
import static ai.tradepilot.tracker.TrackerFixtures.at;
import static ai.tradepilot.tracker.TrackerFixtures.bd;
import static ai.tradepilot.tracker.TrackerFixtures.longSignal;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.marketdata.CandleFeed;
import ai.tradepilot.marketdata.live.RealMarketPriceEvent;
import ai.tradepilot.signal.decision.SignalStatus;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.QueryTimeoutException;

/** Unit tests of {@link SignalTracker} with a mocked repository and candle feed. */
class SignalTrackerTest {

  private final SignalTrackingRepository repository = mock(SignalTrackingRepository.class);
  private final CandleFeed candles = mock(CandleFeed.class);
  private final AtomicReference<Instant> now = new AtomicReference<>(at(180));
  private final Clock clock = mock(Clock.class);
  private final SignalTracker tracker = new SignalTracker(repository, candles, SETTINGS, clock);

  @BeforeEach
  void setUp() {
    when(clock.instant()).thenAnswer(i -> now.get());
  }

  /** Starts with one open signal that has nothing to replay, so live prices apply at once. */
  private void startCaughtUpAt(Instant at) {
    now.set(at);
    when(repository.findOpen()).thenReturn(List.of(longSignal()));
    when(candles.candles(any(), any(), any(), any()))
        .thenReturn(List.of(minute(-1, "101", "101", "101", "101")));
    tracker.start();
    tracker.catchUp();
  }

  /** The states stored so far, in order. */
  private List<SignalStatus> savedStates() {
    var saved = ArgumentCaptor.forClass(PaperTradeRules.Progress.class);
    verify(repository, atLeastOnce()).save(saved.capture());
    return saved.getAllValues().stream().map(p -> p.signal().tracking().status()).toList();
  }

  /** A 1-minute candle opening the given number of minutes after the signal's close. */
  private static Candle minute(int minute, String open, String high, String low, String close) {
    return new Candle(
        "BTCUSD", Timeframe.M1, at(minute), bd(open), bd(high), bd(low), bd(close), bd("1"));
  }

  /** A live tick for BTCUSD. */
  private static RealMarketPriceEvent tick(String price, Instant at) {
    return new RealMarketPriceEvent("BTCUSD", bd(price), at, true);
  }

  @Test
  void writesOnlyWhenASignalChangesState() {
    startCaughtUpAt(at(0));

    tracker.onPrice(tick("101", at(1)));
    tracker.onPrice(tick("102", at(2)));
    verify(repository, never()).save(any());

    tracker.onPrice(tick("100", at(3)));
    tracker.onPrice(tick("80", at(4)));
    var saved = ArgumentCaptor.forClass(PaperTradeRules.Progress.class);
    verify(repository, times(2)).save(saved.capture());
    assertThat(saved.getAllValues())
        .extracting(p -> p.signal().tracking().status())
        .containsExactly(SignalStatus.ACTIVE, SignalStatus.STOPPED);
    assertThat(tracker.openCount()).isZero();
  }

  @Test
  void aStopPassedWhileTheAppWasOffCountsEvenWhenThePriceCameBack() {
    // 28 Dec 2026: stop passed while the app was off, then closed "in profit" at the first live
    // price.
    when(repository.findOpen()).thenReturn(List.of(longSignal()));
    tracker.start();

    tracker.onPrice(tick("125", at(180)));
    verify(repository, never()).save(any());

    when(candles.candles(eq("BTCUSD"), eq(Timeframe.M1), eq(at(0)), eq(at(180))))
        .thenReturn(
            List.of(
                minute(0, "101", "102", "99", "101"),
                minute(20, "95", "96", "89", "92"),
                minute(179, "124", "126", "123", "125")));
    tracker.catchUp();

    assertThat(savedStates()).containsExactly(SignalStatus.ACTIVE, SignalStatus.STOPPED);
    assertThat(tracker.openCount()).isZero();
  }

  @Test
  void aSilenceWhileRunningIsReplayedBeforeLivePricesGoOn() {
    startCaughtUpAt(at(0));
    tracker.onPrice(tick("100", at(1)));

    now.set(at(30));
    when(candles.candles(any(), any(), eq(at(1)), eq(at(30))))
        .thenReturn(
            List.of(
                minute(10, "105", "112", "104", "111"), minute(29, "111", "112", "110", "111")));
    tracker.onPrice(tick("125", at(30)));
    assertThat(savedStates()).containsExactly(SignalStatus.ACTIVE);

    tracker.catchUp();
    tracker.onPrice(tick("121", at(30).plusSeconds(1)));

    verify(repository, times(3)).save(any());
    assertThat(tracker.openCount()).isEqualTo(1);
  }

  @Test
  void waitsForLateCandlesInsteadOfSkippingTheGap() {
    when(repository.findOpen()).thenReturn(List.of(longSignal()));
    tracker.start();
    when(candles.candles(any(), any(), any(), any()))
        .thenThrow(new IllegalStateException("down"))
        .thenReturn(List.of())
        .thenReturn(List.of(minute(0, "101", "102", "99", "101")))
        .thenReturn(
            List.of(minute(10, "95", "96", "89", "92"), minute(179, "95", "96", "94", "95")));

    for (int i = 0; i < 3; i++) {
      tracker.catchUp();
      tracker.onPrice(tick("131", at(180)));
      assertThat(tracker.openCount()).isEqualTo(1);
    }
    tracker.catchUp();

    assertThat(savedStates()).containsExactly(SignalStatus.ACTIVE, SignalStatus.STOPPED);
  }

  @Test
  void aStepThatCouldNotBeStoredIsReplayedAgain() {
    when(repository.findOpen()).thenReturn(List.of(longSignal()));
    tracker.start();
    when(candles.candles(any(), any(), any(), any()))
        .thenReturn(
            List.of(minute(0, "95", "96", "89", "92"), minute(179, "95", "96", "94", "95")));
    doThrow(new QueryTimeoutException("db down")).doNothing().when(repository).save(any());

    tracker.catchUp();
    assertThat(tracker.openCount()).isEqualTo(1);
    tracker.catchUp();

    verify(repository, times(2)).save(any());
    assertThat(tracker.openCount()).isZero();
  }

  @Test
  void keepsTheOldStateWhenTheWriteFailsAndRetriesOnTheNextPrice() {
    startCaughtUpAt(at(0));
    doThrow(new QueryTimeoutException("db down")).doNothing().when(repository).save(any());

    tracker.onPrice(tick("100", at(0).plusSeconds(10)));
    tracker.onPrice(tick("100", at(0).plusSeconds(20)));

    verify(repository, times(2)).save(any());
    assertThat(tracker.openCount()).isEqualTo(1);
  }

  @Test
  void theTestnetsOwnPriceNeverScoresAnIdea() {
    startCaughtUpAt(at(0));

    tracker.onPrice(new RealMarketPriceEvent("BTCUSD", bd("80"), at(1), false));

    verify(repository, never()).save(any());
  }

  @Test
  void ignoresOtherInstruments() {
    startCaughtUpAt(at(0));

    tracker.onPrice(new RealMarketPriceEvent("XAUTUSD", bd("50"), at(1), true));

    verify(repository, never()).save(any());
  }
}
