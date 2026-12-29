package ai.tradepilot.tracker;

import static ai.tradepilot.tracker.TrackerFixtures.SETTINGS;
import static ai.tradepilot.tracker.TrackerFixtures.at;
import static ai.tradepilot.tracker.TrackerFixtures.bd;
import static ai.tradepilot.tracker.TrackerFixtures.candle;
import static ai.tradepilot.tracker.TrackerFixtures.longSignal;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import ai.tradepilot.marketdata.CandleFeed;
import ai.tradepilot.signal.decision.SignalStatus;
import ai.tradepilot.signal.decision.SignalTracking;
import java.time.Clock;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/** Unit tests of {@link SignalRechecker}: only wrong results change. */
class SignalRecheckerTest {

  private final SignalTrackingRepository repository = mock(SignalTrackingRepository.class);
  private final CandleFeed candles = mock(CandleFeed.class);
  private final SignalRechecker rechecker =
      new SignalRechecker(repository, candles, SETTINGS, Clock.fixed(at(180), ZoneOffset.UTC));

  /** Lists one idea with the given recorded ending. */
  private void recorded(SignalStatus status, String resultR) {
    var stored =
        new SignalTracking(status, 0, at(1), at(170), bd("104"), bd(resultR), bd("1"), bd("0"));
    when(repository.findToRecheck(anyInt())).thenReturn(List.of(new Recheck(longSignal(), stored)));
  }

  @Test
  void aWinThatReallyHitItsStopIsCorrected() {
    recorded(SignalStatus.TIMED_OUT, "0.4");
    when(candles.candles(any(), any(), any(), any()))
        .thenReturn(List.of(candle(0, "101", "102", "89", "95")));

    rechecker.run();

    var saved = ArgumentCaptor.forClass(PaperTradeRules.Progress.class);
    verify(repository).correct(saved.capture(), eq(at(180)));
    assertThat(saved.getValue().signal().tracking().status()).isEqualTo(SignalStatus.STOPPED);
    assertThat(saved.getValue().events())
        .extracting(SignalEvent::type)
        .containsExactly(SignalEventType.ACTIVATED, SignalEventType.STOPPED);
  }

  @Test
  void aRightResultIsOnlyTickedOff() {
    recorded(SignalStatus.STOPPED, "-1");
    when(candles.candles(any(), any(), any(), any()))
        .thenReturn(List.of(candle(0, "101", "102", "89", "95")));

    rechecker.run();

    verify(repository).markRechecked(41, at(180));
    verify(repository, never()).correct(any(), any());
  }

  @Test
  void anUnfinishedOrUnreadableIdeaIsTriedAgainLater() {
    recorded(SignalStatus.STOPPED, "-1");
    when(candles.candles(any(), any(), any(), any()))
        .thenReturn(List.of(candle(0, "101", "102", "99", "101")))
        .thenThrow(new IllegalStateException("down"));

    rechecker.run();
    rechecker.run();

    verify(repository, never()).markRechecked(anyLong(), any());
    verify(repository, never()).correct(any(), any());
  }
}
