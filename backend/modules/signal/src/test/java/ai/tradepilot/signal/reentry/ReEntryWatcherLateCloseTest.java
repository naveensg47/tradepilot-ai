package ai.tradepilot.signal.reentry;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.marketdata.CandleClosedEvent;
import ai.tradepilot.marketdata.CandleRepository;
import ai.tradepilot.signal.ailed.AiLedSettings;
import ai.tradepilot.signal.ailed.ReadyTradeFirer;
import ai.tradepilot.signal.ailed.ReadyTradeRepository;
import ai.tradepilot.signal.decision.DecisionRepository;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** A close seen too late never fires a re-entry (R08, ADR-0081); a close in time is checked. */
class ReEntryWatcherLateCloseTest {

  private static final Instant OPEN = Instant.parse("2026-12-17T09:00:00Z");
  private static final Instant CLOSE = OPEN.plus(Duration.ofMinutes(15));

  private final ReEntrySettings settings = mock(ReEntrySettings.class);
  private final AiLedSettings aiLed = mock(AiLedSettings.class);
  private final StopOuts stopOuts = mock(StopOuts.class);
  private final ReadyTradeFirer firer = mock(ReadyTradeFirer.class);
  private final ReadyTradeRepository readyTrades = mock(ReadyTradeRepository.class);
  private ReEntryWatcher watcher;

  @BeforeEach
  void setUp() {
    when(settings.enabled()).thenReturn(true);
    when(settings.window()).thenReturn(Duration.ofMinutes(30));
    when(aiLed.base()).thenReturn(Timeframe.M15);
    when(aiLed.covers("XAUTUSD")).thenReturn(true);
    when(stopOuts.since(any(), any())).thenReturn(List.of());
    watcher =
        new ReEntryWatcher(
            settings,
            aiLed,
            stopOuts,
            mock(DecisionRepository.class),
            mock(CandleRepository.class),
            readyTrades,
            firer);
  }

  @Test
  void aLateCloseChecksNothingAndFiresNothing() {
    Candle closed = candle();

    watcher.onCandleClosed(
        CandleClosedEvent.seen(closed, CLOSE.plus(Duration.ofMinutes(5)), Duration.ofSeconds(90)));

    verifyNoInteractions(stopOuts, readyTrades, firer);
  }

  @Test
  void aCloseInTimeIsChecked() {
    Candle closed = candle();
    Instant seen = CLOSE.plusSeconds(10);

    watcher.onCandleClosed(CandleClosedEvent.seen(closed, seen, Duration.ofSeconds(90)));

    verify(stopOuts).since(eq("XAUTUSD"), eq(seen.minus(Duration.ofMinutes(30))));
  }

  private static Candle candle() {
    BigDecimal p = new BigDecimal("2650");
    return new Candle("XAUTUSD", Timeframe.M15, OPEN, p, p, p, p, BigDecimal.ONE);
  }
}
