package ai.tradepilot.backtest.dayreplay;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import ai.tradepilot.backtest.mapreplay.MapReplayService;
import ai.tradepilot.backtest.mapreplay.ReplayOutcome;
import ai.tradepilot.backtest.mapreplay.ReplayResult;
import ai.tradepilot.backtest.mapreplay.ReplayWindow;
import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.marketdata.CandleRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** Building a past day for playback (ADR-0066). */
class DayReplayServiceTest {

  private static final UUID USER = UUID.randomUUID();
  private static final LocalDate DAY = LocalDate.of(2026, 12, 14);
  private static final Instant NOW = Instant.parse("2026-12-15T06:00:00Z");

  private final DayReplaySource source = mock(DayReplaySource.class);
  private final MapReplayService mapReplay = mock(MapReplayService.class);
  private final CandleRepository stored = mock(CandleRepository.class);
  private final DayReplayService service =
      new DayReplayService(
          source,
          mapReplay,
          stored,
          DayReplaySettings.defaults(),
          Clock.fixed(NOW, ZoneOffset.UTC));

  @Test
  void aDayRunsFromMidnightToMidnightInTheTradersZoneWithEachPlansWhatIf() {
    DayPlan plan =
        DayEventsTest.plan(7, "EXPIRED", DayEventsTest.at(60), DayEventsTest.at(300), null, false);
    when(source.plans(any(), eq("XAUTUSD"), any(), any())).thenReturn(List.of(plan));
    when(mapReplay.oneMinuteCandles(eq("XAUTUSD"), any(), any()))
        .thenReturn(
            List.of(
                candle(DayEventsTest.FROM.minusSeconds(60)),
                candle(DayEventsTest.FROM),
                candle(DayEventsTest.FROM.plusSeconds(60))));
    when(mapReplay.toExpiry(any(), any()))
        .thenReturn(
            new ReplayResult(
                7,
                "XAUTUSD",
                "BREAKOUT",
                4,
                "EXPIRED",
                ReplayWindow.TO_EXPIRY,
                ReplayOutcome.WIN,
                2650.0,
                null,
                null,
                1.0,
                1.4,
                8.0,
                11.0));

    DayReplay day = service.day(USER, "XAUTUSD", DAY);

    assertThat(day.from()).isEqualTo(DayEventsTest.FROM);
    assertThat(day.to()).isEqualTo(DayEventsTest.TO);
    assertThat(day.candleSize()).isEqualTo("1m");
    assertThat(day.candles()).hasSize(2);
    assertThat(day.plans())
        .singleElement()
        .satisfies(v -> {
          assertThat(v.whatIf()).isEqualTo("WIN");
          assertThat(v.whatIfR()).isEqualTo(1.4);
        });
    assertThat(day.note()).isNull();
  }

  @Test
  void withoutOneMinuteHistoryTheStoredFiveMinuteCandlesAreShown() {
    when(mapReplay.oneMinuteCandles(any(), any(), any()))
        .thenThrow(new IllegalStateException("down"));
    when(stored.findRange(eq("XAUTUSD"), eq(Timeframe.M5), any(), any()))
        .thenReturn(List.of(candle(DayEventsTest.FROM)));

    DayReplay day = service.day(USER, "XAUTUSD", DAY);

    assertThat(day.candleSize()).isEqualTo("5m");
    assertThat(day.note()).contains("5-minute");
  }

  @Test
  void todayEndsNowAndTheFutureOrTooOldIsRefused() {
    assertThat(service.day(USER, "XAUTUSD", DAY.plusDays(1)).to()).isEqualTo(NOW);
    assertThatThrownBy(() -> service.day(USER, "XAUTUSD", DAY.plusDays(2)))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> service.day(USER, "XAUTUSD", DAY.minusDays(40)))
        .isInstanceOf(IllegalArgumentException.class);
  }

  private static Candle candle(Instant at) {
    BigDecimal p = new BigDecimal("2650");
    return new Candle(
        "XAUTUSD",
        Timeframe.M1,
        at,
        p,
        p.add(BigDecimal.ONE),
        p.subtract(BigDecimal.ONE),
        p,
        BigDecimal.ONE);
  }
}
