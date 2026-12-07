package ai.tradepilot.tracker;

import static ai.tradepilot.tracker.TrackerFixtures.SETTINGS;
import static ai.tradepilot.tracker.TrackerFixtures.at;
import static ai.tradepilot.tracker.TrackerFixtures.bd;
import static ai.tradepilot.tracker.TrackerFixtures.candle;
import static ai.tradepilot.tracker.TrackerFixtures.longSignal;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import ai.tradepilot.common.domain.Ticker;
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.marketdata.CandleRepository;
import ai.tradepilot.marketdata.live.TickerUpdatedEvent;
import ai.tradepilot.signal.decision.SignalStatus;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.QueryTimeoutException;

/** Unit tests of {@link SignalTracker} with a mocked repository and candle store. */
class SignalTrackerTest {

  private final SignalTrackingRepository repository = mock(SignalTrackingRepository.class);
  private final CandleRepository candles = mock(CandleRepository.class);
  private final Clock clock = Clock.fixed(at(180), ZoneOffset.UTC);
  private final SignalTracker tracker = new SignalTracker(repository, candles, SETTINGS, clock);

  /** A live tick for BTCUSD. */
  private static TickerUpdatedEvent tick(String price, Instant at) {
    return new TickerUpdatedEvent(new Ticker("BTCUSD", bd(price), bd(price), null, null, null, at));
  }

  @Test
  void writesOnlyWhenASignalChangesState() {
    when(repository.findOpen()).thenReturn(List.of(longSignal()));
    when(candles.findRange(eq("BTCUSD"), eq(Timeframe.H1), any(), any())).thenReturn(List.of());
    tracker.start();

    tracker.onTicker(tick("101", at(1)));
    tracker.onTicker(tick("102", at(2)));
    verify(repository, never()).save(any());

    tracker.onTicker(tick("100", at(3)));
    tracker.onTicker(tick("80", at(4)));
    var saved = ArgumentCaptor.forClass(PaperTradeRules.Progress.class);
    verify(repository, times(2)).save(saved.capture());
    assertThat(saved.getAllValues())
        .extracting(p -> p.signal().tracking().status())
        .containsExactly(SignalStatus.ACTIVE, SignalStatus.STOPPED);
    assertThat(tracker.openCount()).isZero();
  }

  @Test
  void catchesUpFromStoredCandlesAtStartup() {
    when(repository.findOpen()).thenReturn(List.of(longSignal()));
    when(candles.findRange(eq("BTCUSD"), eq(Timeframe.H1), eq(at(0)), eq(at(180))))
        .thenReturn(
            List.of(candle(0, "101", "102", "99", "101"), candle(60, "101", "125", "100", "122")));

    tracker.start();

    var saved = ArgumentCaptor.forClass(PaperTradeRules.Progress.class);
    verify(repository, times(2)).save(saved.capture());
    assertThat(saved.getAllValues().get(1).signal().tracking().bestTarget()).isEqualTo(2);
    assertThat(tracker.openCount()).isEqualTo(1);
  }

  @Test
  void keepsTheOldStateWhenTheWriteFailsAndRetriesOnTheNextPrice() {
    when(repository.findOpen()).thenReturn(List.of(longSignal()));
    when(candles.findRange(any(), any(), any(), any())).thenReturn(List.of());
    tracker.start();
    doThrow(new QueryTimeoutException("db down")).doNothing().when(repository).save(any());

    tracker.onTicker(tick("100", at(1)));
    tracker.onTicker(tick("100", at(2)));

    verify(repository, times(2)).save(any());
    assertThat(tracker.openCount()).isEqualTo(1);
  }

  @Test
  void ignoresOtherInstruments() {
    when(repository.findOpen()).thenReturn(List.of(longSignal()));
    when(candles.findRange(any(), any(), any(), any())).thenReturn(List.of());
    tracker.start();

    tracker.onTicker(
        new TickerUpdatedEvent(new Ticker("XAUTUSD", bd("50"), bd("50"), null, null, null, at(1))));

    verify(repository, never()).save(any());
  }
}
